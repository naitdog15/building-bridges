package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.Invalid;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

/**
 * Edits one LIST option: one row per entry (text box, move up, move down, remove), plus "Add entry".
 * Each element is checked with {@code node.validateElement} and the whole list with {@code node.validate};
 * Done is disabled while anything is invalid. {@code onDone == null} opens the list in view-only mode.
 * Done hands the new list to {@code onDone} and returns to the parent; Cancel returns without changes.
 */
public class ListEditorScreen extends Screen {
    private static final int MAX_ELEMENTS = 512;
    private static final int FOOTER_H = 26;
    private static final int BTN = 20;

    private final Screen parent;
    private final BridgeDef bridge;
    private final ConfigNode node;
    private final List<String> original;
    private final List<String> working;
    @Nullable
    private final Consumer<List<String>> onDone;
    private final boolean editable;

    private double savedScroll;
    private int savedFocusIndex = -1;
    private boolean closed;
    private boolean restructurePending;
    private int pendingFocus = -1;

    @Nullable
    private RowList list;
    @Nullable
    private Button addButton;
    @Nullable
    private Button doneButton;
    private int cw;
    private int x0;
    @Nullable
    private Component problem;
    @Nullable
    private Component listProblem;

    public ListEditorScreen(Screen parent, BridgeDef bridge, ConfigNode node, List<String> value,
                            @Nullable Consumer<List<String>> onDone) {
        super(node == null ? Component.literal("List") : labelOf(bridge, node));
        this.parent = parent;
        this.bridge = bridge;
        this.node = node;
        List<String> v = new ArrayList<>();
        if (value != null) {
            for (String s : value) {
                v.add(s == null ? "" : s);
            }
        }
        this.original = List.copyOf(v);
        this.working = v;
        this.onDone = onDone;
        this.editable = onDone != null && node != null && node.isEditable();
    }

    private static Component labelOf(BridgeDef bridge, ConfigNode node) {
        Component c = bridge == null ? null : ConfigUiText.optionLabel(bridge, node);
        return c == null ? Component.literal(node.name()) : c;
    }

    private static Component tr(String suffix, String english, Object... args) {
        return BridgeSettingsScreen.trC1("buildingbridges.configui.list_editor." + suffix, english, args);
    }

    // ------------------------------------------------------------------ validation

    @Nullable
    private Invalid elementProblem(int index) {
        if (this.node == null || index < 0 || index >= this.working.size()) {
            return null;
        }
        try {
            return this.node.validateElement(index, this.working.get(index));
        } catch (RuntimeException e) {
            return Invalid.of("buildingbridges.configui.invalid.validator");
        }
    }

    private void revalidate() {
        this.problem = null;
        this.listProblem = null;
        for (int i = 0; i < this.working.size(); i++) {
            Invalid inv = this.elementProblem(i);
            if (inv != null) {
                this.problem = tr("element_invalid", "Entry %s: %s", i + 1, ConfigUiText.invalid(inv).getString());
                break;
            }
        }
        if (this.problem == null && this.node != null) {
            Invalid whole;
            try {
                whole = this.node.validate(List.copyOf(this.working));
            } catch (RuntimeException e) {
                whole = Invalid.of("buildingbridges.configui.invalid.validator");
            }
            if (whole != null) {
                this.listProblem = ConfigUiText.invalid(whole);
                this.problem = this.listProblem;
            }
        }
        if (this.doneButton != null && this.editable) {
            this.doneButton.active = this.problem == null;
        }
        if (this.addButton != null) {
            this.addButton.active = this.editable && this.working.size() < MAX_ELEMENTS;
        }
        if (this.list != null) {
            for (RowList.Row r : this.list.children()) {
                r.updateInvalid();
            }
        }
    }

    private boolean isModified() {
        return !this.original.equals(this.working);
    }

    private int changeCount() {
        int n = Math.abs(this.original.size() - this.working.size());
        int common = Math.min(this.original.size(), this.working.size());
        for (int i = 0; i < common; i++) {
            if (!this.original.get(i).equals(this.working.get(i))) {
                n++;
            }
        }
        return Math.max(1, n);
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        this.cw = ConfigUiTheme.contentWidth(this.width);
        this.x0 = (this.width - this.cw) / 2;
        int top = 34;
        int bottom = this.height - FOOTER_H - ConfigUiTheme.STATUS_RESERVE;
        RowList l = new RowList(this.minecraft, this.width, this.height, top, Math.max(top + 24, bottom),
                ConfigUiTheme.rowWidth(this.cw));
        this.list = l;
        this.addWidget(l);
        this.rebuildRows();

        int y = this.height - FOOTER_H + 3;
        int gap = ConfigUiTheme.GAP;
        this.addButton = null;
        this.doneButton = null;
        if (this.editable) {
            int bw = (this.cw - 2 * gap) / 3;
            this.addButton = this.addRenderableWidget(Button.builder(tr("add", "Add entry"), b -> this.addEntry(this.working.size()))
                    .bounds(this.x0, y, bw, 20).build());
            this.addRenderableWidget(Button.builder(
                    BridgeSettingsScreen.trC1("buildingbridges.configui.common.cancel", "Cancel"), b -> this.cancel())
                    .bounds(this.x0 + bw + gap, y, bw, 20).build());
            this.doneButton = this.addRenderableWidget(Button.builder(
                    BridgeSettingsScreen.trC1("buildingbridges.configui.common.done", "Done"), b -> this.done())
                    .bounds(this.x0 + 2 * (bw + gap), y, this.cw - 2 * (bw + gap), 20).build());
        } else {
            int w = Math.min(this.cw, 150);
            this.doneButton = this.addRenderableWidget(Button.builder(
                    BridgeSettingsScreen.trC1("buildingbridges.configui.common.back", "Back"), b -> this.back())
                    .bounds((this.width - w) / 2, y, w, 20).build());
        }
        this.revalidate();
    }

    @Override
    protected void rebuildWidgets() {
        this.captureState();
        super.rebuildWidgets();
    }

    private void captureState() {
        if (this.list == null) {
            return;
        }
        this.savedScroll = this.list.getScrollAmount();
        RowList.Row f = this.list.getFocused();
        this.savedFocusIndex = f != null && this.getFocused() == this.list ? f.index : -1;
    }

    private void rebuildRows() {
        if (this.list == null) {
            return;
        }
        List<RowList.Row> rows = new ArrayList<>();
        for (int i = 0; i < this.working.size(); i++) {
            rows.add(this.list.new Row(i));
        }
        this.list.setRows(rows);
        this.list.setScrollAmount(this.savedScroll);
        if (this.savedFocusIndex >= 0 && this.savedFocusIndex < rows.size()) {
            RowList.Row r = rows.get(this.savedFocusIndex);
            this.setFocused(this.list);
            this.list.focusRow(r);
        }
    }

    /**
     * Schedule a row rebuild after a structural change (add, move, remove). It runs once the current input event has
     * finished: on a mouse click the list re-focuses the clicked (now removed) row after the button handler returns,
     * and a later Space/Enter on that stale row would repeat the action with an outdated index.
     */
    private void restructure(int focusIndex) {
        this.pendingFocus = focusIndex;
        this.restructurePending = true;
        this.revalidate();
    }

    private void applyPendingRestructure() {
        if (!this.restructurePending) {
            return;
        }
        this.restructurePending = false;
        int focusIndex = this.pendingFocus;
        if (this.list != null) {
            this.savedScroll = this.list.getScrollAmount();
        }
        this.savedFocusIndex = focusIndex;
        this.rebuildRows();
        if (this.list != null && focusIndex >= 0 && focusIndex < this.list.children().size()) {
            this.list.reveal(this.list.children().get(focusIndex));
        }
        this.revalidate();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean r = super.mouseClicked(mouseX, mouseY, button);
        this.applyPendingRestructure();
        return r;
    }

    @Override
    public void tick() {
        super.tick();
        this.applyPendingRestructure();
        if (this.list != null) {
            for (RowList.Row r : this.list.children()) {
                r.box.tick();
            }
        }
    }

    // ------------------------------------------------------------------ actions

    private void addEntry(int at) {
        if (!this.editable || this.working.size() >= MAX_ELEMENTS) {
            return;
        }
        int i = Math.max(0, Math.min(at, this.working.size()));
        this.working.add(i, "");
        this.restructure(i);
    }

    private void move(int index, int dir) {
        int j = index + dir;
        if (!this.editable || index < 0 || j < 0 || index >= this.working.size() || j >= this.working.size()) {
            return;
        }
        String a = this.working.get(index);
        this.working.set(index, this.working.get(j));
        this.working.set(j, a);
        this.restructure(j);
    }

    private void remove(int index) {
        if (!this.editable || index < 0 || index >= this.working.size()) {
            return;
        }
        this.working.remove(index);
        this.restructure(Math.min(index, this.working.size() - 1));
    }

    private void done() {
        if (this.closed) {
            return;
        }
        if (!this.editable) {
            this.back();
            return;
        }
        this.revalidate();
        if (this.problem != null) {
            return;
        }
        this.closed = true;
        if (this.isModified() && this.onDone != null) {
            this.onDone.accept(List.copyOf(this.working));
        }
        this.back();
    }

    private void cancel() {
        if (this.editable && this.isModified() && this.minecraft != null) {
            this.minecraft.setScreen(new UnsavedChangesScreen(this, this.changeCount(),
                    () -> {
                        this.minecraft.setScreen(this);
                        this.done();
                    },
                    this::back));
            return;
        }
        this.back();
    }

    private void back() {
        this.closed = true;
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        this.cancel();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_S) {
            this.applyPendingRestructure();
            this.done();
            return true;
        }
        boolean r = super.keyPressed(keyCode, scanCode, modifiers);
        this.applyPendingRestructure();
        return r;
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        if (this.list != null) {
            this.list.render(g, mouseX, mouseY, partialTick);
        }
        String title = ConfigUiTheme.ellipsize(this.font, this.title.getString(), this.cw);
        g.drawCenteredString(this.font, Component.literal(title).withStyle(ChatFormatting.BOLD), this.width / 2, 8,
                ConfigUiTheme.COLOR_TEXT);
        String sub = tr("count", "%s of %s entries", this.working.size(), MAX_ELEMENTS).getString()
                + (this.editable ? "" : "  " + tr("view_only", "(view only)").getString())
                + (this.isModified() ? "  *" : "");
        g.drawCenteredString(this.font, ConfigUiTheme.ellipsize(this.font, sub, this.cw), this.width / 2, 20,
                this.isModified() ? ConfigUiTheme.COLOR_WARN : ConfigUiTheme.COLOR_DIM);
        if (this.working.isEmpty()) {
            g.drawCenteredString(this.font, tr("empty", "No entries").getString(), this.width / 2, 34 + 12,
                    ConfigUiTheme.COLOR_DIM);
        }
        super.render(g, mouseX, mouseY, partialTick);
        if (this.problem != null) {
            g.drawString(this.font, ConfigUiTheme.ellipsize(this.font, this.problem.getString(), this.cw), this.x0,
                    this.height - FOOTER_H - ConfigUiTheme.STATUS_RESERVE + 2, ConfigUiTheme.COLOR_ERROR, false);
        }
        if (mouseY >= 6 && mouseY < 30 && this.node != null && this.node.comment() != null && !this.node.comment().isBlank()) {
            List<FormattedCharSequence> tip = new ArrayList<>();
            int maxW = Math.max(100, Math.min(320, this.width - 30));
            for (String line : this.node.comment().split("\n")) {
                tip.addAll(this.font.split(Component.literal(line), maxW));
            }
            this.setTooltipForNextRenderPass(tip);
        }
    }

    // ------------------------------------------------------------------ list widget

    /** Rows of the list editor; one {@link Row} per element, rebuilt on structural changes. */
    final class RowList extends ContainerObjectSelectionList<RowList.Row> {
        private final int rowW;

        RowList(Minecraft mc, int width, int height, int top, int bottom, int rowW) {
            super(mc, width, height, top, bottom, 24);
            this.rowW = Math.max(80, rowW);
        }

        @Override
        public int getRowWidth() {
            return this.rowW;
        }

        @Override
        protected int getScrollbarPosition() {
            return this.getRowRight() + 2;
        }

        void setRows(List<Row> rows) {
            this.replaceEntries(rows);
        }

        void focusRow(Row r) {
            this.setFocused(r);
            r.setFocused(r.box);
        }

        void reveal(Row r) {
            this.ensureVisible(r);
        }

        final class Row extends ContainerObjectSelectionList.Entry<Row> {
            final int index;
            final ValidatedEditBox box;
            private final Button up;
            private final Button down;
            private final Button remove;
            private final List<NarratableEntry> narration;

            Row(int index) {
                this.index = index;
                Font font = ListEditorScreen.this.font;
                this.box = new ValidatedEditBox(font, 0, 0, 100, 18,
                        tr("entry", "Entry %s", index + 1), ValidatedEditBox.STRING_MAX);
                this.box.setValueSilently(ListEditorScreen.this.working.get(index));
                this.box.setEditable(ListEditorScreen.this.editable);
                this.box.setOnEdit(text -> {
                    if (!ListEditorScreen.this.editable || this.index >= ListEditorScreen.this.working.size()) {
                        return;
                    }
                    ListEditorScreen.this.working.set(this.index, text);
                    ListEditorScreen.this.revalidate();
                });
                this.up = Button.builder(Component.literal("\u2191"), b -> ListEditorScreen.this.move(this.index, -1))
                        .bounds(0, 0, BTN, BTN).build();
                this.down = Button.builder(Component.literal("\u2193"), b -> ListEditorScreen.this.move(this.index, 1))
                        .bounds(0, 0, BTN, BTN).build();
                this.remove = Button.builder(Component.literal("x"), b -> ListEditorScreen.this.remove(this.index))
                        .bounds(0, 0, BTN, BTN).build();
                boolean ed = ListEditorScreen.this.editable;
                int n = ListEditorScreen.this.working.size();
                this.up.active = ed && index > 0;
                this.down.active = ed && index < n - 1;
                this.remove.active = ed;
                this.up.visible = ed;
                this.down.visible = ed;
                this.remove.visible = ed;
                this.narration = List.of(
                        new OptionEntry.Narration(this.box, () -> tr("entry", "Entry %s", this.index + 1)),
                        new OptionEntry.Narration(this.up, () -> tr("move_up", "Move entry %s up", this.index + 1)),
                        new OptionEntry.Narration(this.down, () -> tr("move_down", "Move entry %s down", this.index + 1)),
                        new OptionEntry.Narration(this.remove, () -> tr("remove", "Remove entry %s", this.index + 1)));
                this.updateInvalid();
            }

            void updateInvalid() {
                Invalid inv = ListEditorScreen.this.elementProblem(this.index);
                this.box.setInvalid(inv == null ? null : ConfigUiText.invalid(inv));
            }

            @Override
            public void render(GuiGraphics g, int i, int top, int left, int width, int height, int mouseX, int mouseY,
                               boolean hovered, float partialTick) {
                Font font = ListEditorScreen.this.font;
                String num = (this.index + 1) + ".";
                int numW = Math.max(18, font.width("512.") + 2);
                g.drawString(font, num, left + numW - font.width(num) - 2, top + 6, ConfigUiTheme.COLOR_DIM, false);
                int buttons = ListEditorScreen.this.editable ? 3 * BTN + 2 * 2 + ConfigUiTheme.GAP : 0;
                int boxX = left + numW + 1;
                int boxW = Math.max(20, width - numW - 2 - buttons);
                this.box.setX(boxX);
                this.box.setY(top + 1);
                this.box.setWidth(boxW);
                this.box.render(g, mouseX, mouseY, partialTick);
                if (ListEditorScreen.this.editable) {
                    int bx = left + width - 3 * BTN - 4;
                    this.up.setX(bx);
                    this.up.setY(top);
                    this.down.setX(bx + BTN + 2);
                    this.down.setY(top);
                    this.remove.setX(bx + 2 * (BTN + 2));
                    this.remove.setY(top);
                    this.up.render(g, mouseX, mouseY, partialTick);
                    this.down.render(g, mouseX, mouseY, partialTick);
                    this.remove.render(g, mouseX, mouseY, partialTick);
                }
                Component inv = this.box.invalid();
                if (hovered && inv != null && this.box.isMouseOver(mouseX, mouseY)
                        && mouseY >= RowList.this.y0 && mouseY <= RowList.this.y1) {
                    ListEditorScreen.this.setTooltipForNextRenderPass(
                            font.split(inv.copy().withStyle(ChatFormatting.RED), Math.max(100, Math.min(320, ListEditorScreen.this.width - 30))));
                }
            }

            @Override
            public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
                if (ListEditorScreen.this.editable && this.getFocused() == this.box
                        && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                    ListEditorScreen.this.addEntry(this.index + 1);
                    return true;
                }
                return super.keyPressed(keyCode, scanCode, modifiers);
            }

            @Override
            public List<? extends GuiEventListener> children() {
                if (!ListEditorScreen.this.editable) {
                    return List.of(this.box);
                }
                return List.<AbstractWidget>of(this.box, this.up, this.down, this.remove);
            }

            @Override
            public List<? extends NarratableEntry> narratables() {
                return ListEditorScreen.this.editable ? this.narration : this.narration.subList(0, 1);
            }
        }
    }
}
