package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues;
import com.temog.notminelegacy.buildingbridges.configui.model.EditError;
import com.temog.notminelegacy.buildingbridges.configui.model.Invalid;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * One option row: {@code [label][GAP][widget][GAP][reset]} on one line when wide, or label on the first line and
 * widget + reset on the second when stacked (§5.6). Rows never cache values: every refresh pulls from the draft,
 * so undo, redo, rebase and a second row bound to the same key (the master row) all stay consistent.
 */
public abstract class OptionEntry extends SettingsListWidget.Entry {
    protected static final int WIDGET_H = 20;
    private static final int DIRTY_RESERVE = 7;

    protected final BridgeSettingsScreen screen;
    protected final ConfigNode node;
    protected final KeyRef key;
    protected final int depth;
    protected final boolean editable;
    protected final Component label;
    protected final Button resetButton;
    private final Map<AbstractWidget, Narration> narrations = new IdentityHashMap<>();

    protected int rowLeft;
    protected int rowTop;
    protected int rowWidth;
    protected int labelX;
    protected int labelY;
    protected int labelW;
    protected int widgetX;
    protected int widgetY;
    protected int widgetW;

    protected OptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        this.screen = screen;
        this.node = node;
        this.key = node.key();
        this.depth = Math.max(0, depth);
        this.editable = screen.isEditable(node);
        Component l = ConfigUiText.optionLabel(screen.bridge(), node);
        this.label = l == null ? Component.literal(node.name()) : l;
        this.resetButton = Button.builder(Component.literal("\u21BA"), b -> this.onReset())
                .bounds(0, 0, ConfigUiTheme.RESET_W, WIDGET_H).build();
        this.resetButton.visible = this.hasReset();
    }

    protected static Font font() {
        return Minecraft.getInstance().font;
    }

    @Override
    public Object identity() {
        return this.key;
    }

    public KeyRef key() {
        return this.key;
    }

    public ConfigNode node() {
        return this.node;
    }

    @Nullable
    protected Object value() {
        return this.screen.draft().get(this.key);
    }

    protected boolean hasReset() {
        return true;
    }

    /** True when the value (or the raw text shown for it) differs from the spec default. */
    protected boolean differsFromDefault() {
        if (this.screen.draft().raw(this.key) != null) {
            return true;
        }
        Object v = this.value();
        Object def = this.node.defaultValue();
        return v != null && def != null && !ConfigValues.same(v, def);
    }

    protected void onReset() {
        if (!this.editable || !this.differsFromDefault()) {
            return;
        }
        this.screen.draft().resetToDefault(this.key);
        this.screen.onValueChanged(this.key);
    }

    @Override
    public final void refresh() {
        Object v = this.value();
        this.resetButton.active = this.editable && this.differsFromDefault();
        this.refreshWidget(v);
    }

    /** Push the draft value into the widget(s) without firing callbacks. {@code v} may be null (unknown). */
    protected abstract void refreshWidget(@Nullable Object v);

    /** Focusable widgets of this row in tab order, excluding the reset button. */
    protected abstract List<AbstractWidget> widgets();

    /** Position the widget(s) inside the widget area. */
    protected abstract void layoutWidgets(int x, int y, int w, int h);

    /** Extra drawing after the widgets (state text etc.). */
    protected void renderExtras(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
    }

    /** Extra tooltip lines when the mouse is over the widget area; null for none. */
    @Nullable
    protected List<Component> widgetTooltip() {
        return null;
    }

    /** Whether this row draws the red invalid frame itself (widgets that frame themselves return false). */
    protected boolean drawsInvalidFrame() {
        return true;
    }

    /** The current problem with this row's value, or null: a draft validation failure or a server error. */
    @Nullable
    protected Component problem() {
        Invalid inv = this.screen.invalidFor(this.key);
        if (inv != null) {
            return ConfigUiText.invalid(inv);
        }
        EditError err = this.screen.serverErrorFor(this.key);
        if (err != null) {
            return ConfigUiText.error(err);
        }
        return null;
    }

    protected List<Component> labelTooltip() {
        List<Component> out = new ArrayList<>();
        List<Component> base = ConfigUiText.optionTooltip(this.screen.bridge(), this.node);
        if (base != null) {
            out.addAll(base);
        }
        if (out.isEmpty()) {
            out.add(this.label);
        }
        Object v = this.value();
        if (v != null && !(v instanceof List<?>)) {
            out.add(BridgeSettingsScreen.tr("current", "Current: %s", ConfigValues.display(v))
                    .copy().withStyle(ChatFormatting.GRAY));
        }
        if (this.screen.draft().isDirty(this.key)) {
            out.add(BridgeSettingsScreen.tr("unsaved_value", "Changed, not saved yet").copy().withStyle(ChatFormatting.YELLOW));
        }
        if (!this.editable) {
            out.add(this.screen.readOnlyReason(this.node).copy().withStyle(ChatFormatting.GRAY));
        }
        Component p = this.problem();
        if (p != null) {
            out.add(p.copy().withStyle(ChatFormatting.RED));
        }
        return out;
    }

    protected void computeLayout(int top, int left, int width, int height) {
        this.rowLeft = left;
        this.rowTop = top;
        this.rowWidth = width;
        int indent = Math.min(this.depth, 4) * 6;
        if (!this.screen.isStacked()) {
            int lw = ConfigUiTheme.labelWidth(width);
            this.labelX = left + indent;
            this.labelW = Math.max(10, lw - indent);
            this.labelY = top + (Math.max(height, WIDGET_H) - 8) / 2;
            this.widgetX = left + lw + ConfigUiTheme.GAP;
            this.widgetY = top;
            this.widgetW = Math.max(20, ConfigUiTheme.widgetWidth(width));
        } else {
            this.labelX = left + indent;
            this.labelW = Math.max(10, width - indent);
            this.labelY = top + 1;
            this.widgetX = left;
            this.widgetY = top + 11;
            this.widgetW = Math.max(20, ConfigUiTheme.widgetWidth(width));
        }
    }

    @Override
    public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                       boolean hovered, float partialTick) {
        this.computeLayout(top, left, width, height);
        Font font = font();
        boolean dirty = this.screen.draft().isDirty(this.key);
        if (dirty) {
            g.drawString(font, "*", this.labelX, this.labelY, ConfigUiTheme.COLOR_WARN, false);
        }
        int textX = this.labelX + DIRTY_RESERVE;
        String text = ConfigUiTheme.ellipsize(font, this.label.getString(), this.labelW - DIRTY_RESERVE);
        g.drawString(font, text, textX, this.labelY, this.editable ? ConfigUiTheme.COLOR_TEXT : ConfigUiTheme.COLOR_DIM, false);

        this.layoutWidgets(this.widgetX, this.widgetY, this.widgetW, WIDGET_H);
        for (AbstractWidget w : this.widgets()) {
            w.render(g, mouseX, mouseY, partialTick);
        }
        this.renderExtras(g, mouseX, mouseY, partialTick);
        if (this.resetButton.visible) {
            this.resetButton.setX(left + width - ConfigUiTheme.RESET_W);
            this.resetButton.setY(this.widgetY);
            this.resetButton.render(g, mouseX, mouseY, partialTick);
        }
        Component problem = this.problem();
        if (problem != null && this.drawsInvalidFrame()) {
            g.renderOutline(this.widgetX - 1, this.widgetY - 1, this.widgetW + 2, WIDGET_H + 2, ConfigUiTheme.COLOR_ERROR);
        }

        if (hovered && this.screen.isInList(mouseX, mouseY)) {
            if (inside(mouseX, mouseY, this.labelX, this.labelY - 2, this.labelW + DIRTY_RESERVE, 12)) {
                this.screen.offerTooltip(this.labelTooltip());
            } else if (inside(mouseX, mouseY, this.widgetX, this.widgetY, this.widgetW, WIDGET_H)) {
                List<Component> tip = new ArrayList<>();
                List<Component> extra = this.widgetTooltip();
                if (extra != null) {
                    tip.addAll(extra);
                }
                if (problem != null) {
                    tip.add(problem.copy().withStyle(ChatFormatting.RED));
                }
                if (!tip.isEmpty()) {
                    this.screen.offerTooltip(tip);
                }
            } else if (this.resetButton.visible
                    && inside(mouseX, mouseY, this.resetButton.getX(), this.resetButton.getY(), ConfigUiTheme.RESET_W, WIDGET_H)) {
                Object def = this.node.defaultValue();
                this.screen.offerTooltip(List.of(
                        BridgeSettingsScreen.tr("reset_option", "Reset to default"),
                        BridgeSettingsScreen.tr("default_value", "Default: %s", ConfigValues.display(def))
                                .copy().withStyle(ChatFormatting.GRAY)));
            }
        }
    }

    protected static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public List<? extends GuiEventListener> children() {
        List<GuiEventListener> out = new ArrayList<>(this.widgets());
        if (this.resetButton.visible) {
            out.add(this.resetButton);
        }
        return out;
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
        List<NarratableEntry> out = new ArrayList<>();
        for (AbstractWidget w : this.widgets()) {
            out.add(this.narrations.computeIfAbsent(w, k -> new Narration(k, () -> this.label)));
        }
        if (this.resetButton.visible) {
            out.add(this.narrations.computeIfAbsent(this.resetButton, k -> new Narration(k,
                    () -> BridgeSettingsScreen.tr("reset_named", "Reset %s", this.label.getString()))));
        }
        return out;
    }

    /** Narrates the row label first, then the wrapped widget (label + value for every option widget). */
    static final class Narration implements NarratableEntry {
        private final AbstractWidget widget;
        private final Supplier<Component> label;

        Narration(AbstractWidget widget, Supplier<Component> label) {
            this.widget = widget;
            this.label = label;
        }

        @Override
        public NarrationPriority narrationPriority() {
            return this.widget.narrationPriority();
        }

        @Override
        public boolean isActive() {
            return this.widget.isActive();
        }

        @Override
        public void updateNarration(NarrationElementOutput out) {
            Component l = this.label.get();
            if (l != null) {
                out.add(NarratedElementType.TITLE, l);
            }
            this.widget.updateNarration(out.nest());
        }
    }
}
