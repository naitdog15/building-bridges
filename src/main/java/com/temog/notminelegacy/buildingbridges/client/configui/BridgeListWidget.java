package com.temog.notminelegacy.buildingbridges.client.configui;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.Badges;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ToggleSwitchButton;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterState;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The scrolling bridge list: group header rows plus one card row per bridge with icon, name, badge line, master
 * switch and a Settings/Info button. Rows are built from {@link RowModel}s computed by {@link BridgeListScreen};
 * the widget itself never touches the session or the catalog.
 */
public class BridgeListWidget extends ContainerObjectSelectionList<BridgeListWidget.Row> {
    private static final int TOGGLE_W = 30, TOGGLE_H = 16, ICON = 16, SETTINGS_MAX_W = 56, DOUBLE_CLICK_MS = 250;

    private final BridgeListScreen screen;
    private final int contentWidth;

    public BridgeListWidget(BridgeListScreen screen, Minecraft mc, int width, int height, int top, int bottom,
                            int contentWidth) {
        super(mc, width, height, top, bottom, ConfigUiTheme.ROW_HEIGHT);
        this.screen = screen;
        this.contentWidth = contentWidth;
    }

    // ---------------------------------------------------------------- layout overrides (1.20.1 hardcodes 220 / +124)

    @Override
    public int getRowWidth() {
        return ConfigUiTheme.rowWidth(contentWidth);
    }

    @Override
    protected int getScrollbarPosition() {
        return getRowRight() + 2;
    }

    // ---------------------------------------------------------------- entries and selection

    public void setRows(Collection<Row> rows) {
        replaceEntries(rows);
    }

    public int bridgeRowCount() {
        int n = 0;
        for (Row r : children()) if (r instanceof BridgeRow) n++;
        return n;
    }

    public List<BridgeRow> bridgeRows() {
        List<BridgeRow> out = new ArrayList<>();
        for (Row r : children()) if (r instanceof BridgeRow b) out.add(b);
        return out;
    }

    /** Id of the selected bridge row, or null. */
    public String selectedId() {
        Row r = getSelected();
        return r instanceof BridgeRow b ? b.model.def().id() : null;
    }

    public BridgeRow selectedRow() {
        Row r = getSelected();
        return r instanceof BridgeRow b ? b : null;
    }

    public void selectById(String id) {
        if (id == null) {
            setSelected(null);
            return;
        }
        for (Row r : children()) {
            if (r instanceof BridgeRow b && id.equals(b.model.def().id())) {
                setSelected(r);
                return;
            }
        }
        setSelected(null);
    }

    /** Moves the selection to the next bridge row in {@code dir} (-1 up, +1 down), skipping headers. */
    public void moveSelection(int dir) {
        List<Row> rows = children();
        if (rows.isEmpty() || dir == 0) return;
        int start = getSelected() == null ? (dir > 0 ? -1 : rows.size()) : rows.indexOf(getSelected());
        for (int i = start + dir; i >= 0 && i < rows.size(); i += dir) {
            Row r = rows.get(i);
            if (r instanceof BridgeRow) {
                setSelected(r);
                ensureVisible(r);
                return;
            }
        }
    }

    /** Which part of a bridge row had focus before a rebuild: 0 = the row itself, 1 = the switch, 2 = the button. */
    public record FocusMemo(String id, int part) {}

    /** Call before {@link #setRows}: remembers the focused bridge row (by id) and which widget in it had focus. */
    public FocusMemo captureFocus() {
        Row f = getFocused();
        if (f instanceof BridgeRow b) {
            GuiEventListener inner = b.getFocused();
            int part = inner != null && inner == b.toggle ? 1 : inner != null && inner == b.button ? 2 : 0;
            return new FocusMemo(b.model.def().id(), part);
        }
        return null;
    }

    /**
     * Call after {@link #setRows}: moves focus off any entry that is no longer in the list (vanilla keeps a dead
     * entry focused after replaceEntries) onto the new row for the same bridge, or clears it.
     */
    public void restoreFocus(FocusMemo memo) {
        Row f = getFocused();
        if (f != null && children().contains(f)) return;
        if (memo != null) {
            for (BridgeRow r : bridgeRows()) {
                if (memo.id().equals(r.model.def().id())) {
                    setFocused(r);
                    if (memo.part() == 1 && r.toggle != null) r.setFocused(r.toggle);
                    else if (memo.part() == 2 && r.button != null) r.setFocused(r.button);
                    return;
                }
            }
        }
        if (f != null) setFocused(null);
    }

    /** Selects the first bridge row when nothing is selected. */
    public void selectFirstIfNone() {
        if (getSelected() != null) return;
        moveSelection(1);
    }

    // ---------------------------------------------------------------- data handed in by the screen

    /** One badge on a row's second line. */
    public record Badge(Component text, int color) {}

    /**
     * Everything a bridge row shows. Built by the screen from the session; immutable once built.
     *
     * @param toggleShown   false for NONE masters ("Always on")
     * @param toggleEnabled false when read-only, unavailable, loading or a request is in flight
     * @param buttonLabel   "Settings", "Info" or null for no button
     */
    public record RowModel(BridgeDef def, Component name, ItemStack icon, boolean dimmed,
                           boolean toggleShown, boolean toggleEnabled, boolean pending, MasterState configured,
                           List<Badge> badges, List<Component> tooltip, Component toggleTooltip,
                           Component buttonLabel, Component buttonTooltip) {}

    // ---------------------------------------------------------------- rows

    public abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
    }

    /** A centred group title between two rules, e.g. "Creatures (12)". */
    public static final class HeaderRow extends Row {
        private final Component label;

        public HeaderRow(Component label) {
            this.label = label == null ? Component.empty() : label;
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            String text = ConfigUiTheme.ellipsize(font, label.getString(), Math.max(0, width - 40));
            int tw = font.width(text);
            int cx = left + width / 2;
            int ty = top + (height - 8) / 2 + 2;
            g.drawString(font, text, cx - tw / 2, ty, ConfigUiTheme.COLOR_HEADER, true);
            int lineY = ty + 4;
            int gap = tw / 2 + 6;
            if (cx - gap > left + 4) g.fill(left + 4, lineY, cx - gap, lineY + 1, 0x60FFFFFF);
            if (cx + gap < left + width - 4) g.fill(cx + gap, lineY, left + width - 4, lineY + 1, 0x60FFFFFF);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    /** One bridge: icon, name, badge line, master switch and Settings/Info button. */
    public final class BridgeRow extends Row {
        final RowModel model;
        private final ToggleSwitchButton toggle;
        private final Button button;
        private final List<AbstractWidget> widgets = new ArrayList<>();
        private long lastClick;

        public BridgeRow(RowModel model) {
            this.model = model;
            if (model.toggleShown()) {
                boolean on = model.configured() == MasterState.ON;
                toggle = new ToggleSwitchButton(0, 0, TOGGLE_W, TOGGLE_H, on,
                        next -> screen.onToggle(model.def(), next));
                toggle.setMixed(model.configured() == MasterState.MIXED);
                toggle.setPending(model.pending());
                toggle.active = model.toggleEnabled();
                toggle.setLabel(model.name());
                if (model.toggleTooltip() != null) toggle.setTooltip(Tooltip.create(model.toggleTooltip()));
                widgets.add(toggle);
            } else {
                toggle = null;
            }
            if (model.buttonLabel() != null) {
                Font font = Minecraft.getInstance().font;
                int w = Math.min(SETTINGS_MAX_W, font.width(model.buttonLabel()) + 8);
                button = Button.builder(model.buttonLabel(), b -> screen.openSettings(model.def()))
                        .bounds(0, 0, w, 20)
                        .tooltip(model.buttonTooltip() == null ? null : Tooltip.create(model.buttonTooltip()))
                        .build();
                widgets.add(button);
            } else {
                button = null;
            }
        }

        public RowModel model() {
            return model;
        }

        /** Presses the master switch as a click would (keyboard Space). */
        public void pressToggle() {
            if (toggle != null && toggle.active && !toggle.isPending()) {
                toggle.playDownSound(Minecraft.getInstance().getSoundManager());
                toggle.onPress();
            }
        }

        public boolean canOpen() {
            return button != null;
        }

        @Override
        public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                           boolean hovered, float partialTick) {
            Font font = Minecraft.getInstance().font;
            // The screen owns the selection: vanilla clears getSelected() whenever the list loses focus.
            boolean selected = model.def().id().equals(screen.selectedId());

            if (selected) {
                int c = BridgeListWidget.this.isFocused() ? 0xC0FFFFFF : 0x80808080;
                g.renderOutline(left - 2, top - 2, width + 4, height + 4, c);
            }
            if (hovered || selected) g.fill(left - 1, top - 1, left + width + 1, top + height + 1, 0x18FFFFFF);

            // Icon.
            int iconY = top + (height - ICON) / 2;
            g.renderItem(model.icon(), left, iconY);
            if (model.dimmed()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.fill(left, iconY, left + ICON, iconY + ICON, ConfigUiTheme.COLOR_ROW_DIM_OVERLAY);
                g.pose().popPose();
            }

            // Right side widgets.
            int right = left + width;
            int buttonW = button == null ? 0 : button.getWidth();
            if (button != null) {
                button.setX(right - buttonW);
                button.setY(top + (height - button.getHeight()) / 2);
            }
            int toggleX = right - (buttonW > 0 ? buttonW + ConfigUiTheme.GAP : 0) - TOGGLE_W;
            if (toggle != null) {
                toggle.setX(toggleX);
                toggle.setY(top + (height - TOGGLE_H) / 2);
            }

            // Name and badge line share the text budget left of the widgets.
            int textX = left + ICON + ConfigUiTheme.GAP;
            int textRight = (toggle != null ? toggleX : right - (buttonW > 0 ? buttonW : 0)) - ConfigUiTheme.GAP;
            int budget = Math.max(0, textRight - textX);
            int nameColor = model.dimmed() ? ConfigUiTheme.COLOR_DIM : ConfigUiTheme.COLOR_TEXT;
            g.drawString(font, ConfigUiTheme.ellipsize(font, model.name().getString(), budget), textX, top + 1,
                    nameColor, true);

            int bx = textX, by = top + 12;
            for (Badge b : model.badges()) {
                int remaining = textX + budget - bx;
                if (remaining <= 0) break;
                int used = Badges.draw(g, font, bx, by, b.text(), b.color(), remaining);
                if (used <= 0) break;
                bx += used;
            }

            for (AbstractWidget w : widgets) w.render(g, mouseX, mouseY, partialTick);

            // Row tooltip (summary, every badge in full, notes) when not over a widget.
            if (hovered && !overWidget(mouseX, mouseY) && mouseX >= left && mouseX < textRight
                    && Minecraft.getInstance().screen == screen) {
                List<FormattedCharSequence> lines = ConfigUiText.wrap(font, model.tooltip(), 240);
                if (!lines.isEmpty()) screen.setTooltipForNextRenderPass(lines);
            }
        }

        private boolean overWidget(double mx, double my) {
            for (AbstractWidget w : widgets) if (w.visible && w.isMouseOver(mx, my)) return true;
            return false;
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (super.mouseClicked(mouseX, mouseY, button)) return true;
            if (button != 0) return false;
            long now = Util.getMillis();
            boolean dbl = model.def().id().equals(screen.selectedId()) && now - lastClick < DOUBLE_CLICK_MS;
            lastClick = now;
            BridgeListWidget.this.setSelected(this);
            screen.onRowSelected(model.def().id());
            if (dbl && canOpen()) screen.openSettings(model.def());
            return true;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return widgets;
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return widgets;
        }
    }
}
