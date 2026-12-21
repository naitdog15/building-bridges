package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiText;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * A spec section. The label area is a focusable flat button (click, Enter or Space toggles collapse; marker "+"/"-"),
 * and a "Reset section" button sits on the right. Collapse state lives in the screen for its whole lifetime.
 */
public class SectionHeaderEntry extends SettingsListWidget.Entry {
    private final BridgeSettingsScreen screen;
    private final ConfigNode section;
    private final int depth;
    private final Component label;
    private final HeaderButton header;
    private final Button resetButton;
    private final int leafCount;
    private final OptionEntry.Narration resetNarration;

    public SectionHeaderEntry(BridgeSettingsScreen screen, ConfigNode section, int depth) {
        this.screen = screen;
        this.section = section;
        this.depth = Math.max(0, depth);
        Component l = ConfigUiText.optionLabel(screen.bridge(), section);
        this.label = l == null ? Component.literal(section.name()) : l;
        this.leafCount = screen.leafCount(section);
        this.header = new HeaderButton();
        this.resetButton = Button.builder(Component.empty(), b -> screen.resetSection(section))
                .bounds(0, 0, ConfigUiTheme.RESET_W, OptionEntry.WIDGET_H).build();
        this.resetNarration = new OptionEntry.Narration(this.resetButton,
                () -> BridgeSettingsScreen.tr("reset_section_named", "Reset section %s", this.label.getString()));
        this.refresh();
    }

    @Override
    public Object identity() {
        return this.section.key();
    }

    public KeyRef key() {
        return this.section.key();
    }

    @Override
    public void refresh() {
        this.resetButton.active = this.screen.isSectionResettable(this.section);
    }

    private boolean expanded() {
        return this.screen.isFilterActive() || this.screen.isExpanded(this.section);
    }

    @Override
    public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                       boolean hovered, float partialTick) {
        Font font = Minecraft.getInstance().font;
        boolean wide = !this.screen.isStacked();
        String resetText = BridgeSettingsScreen.tr("reset_section", "Reset section").getString();
        int resetW = wide ? Math.min(font.width(resetText) + 8, 90) : ConfigUiTheme.RESET_W;
        this.resetButton.setMessage(Component.literal(wide ? resetText : "\u21BA"));
        this.resetButton.setWidth(resetW);
        int rowH = Math.max(height, OptionEntry.WIDGET_H);
        int y = top + (rowH - OptionEntry.WIDGET_H) / 2;
        this.resetButton.setX(left + width - resetW);
        this.resetButton.setY(y);

        int indent = Math.min(this.depth, 4) * 6;
        this.header.setX(left + indent);
        this.header.setY(y);
        this.header.setWidth(Math.max(20, width - indent - resetW - ConfigUiTheme.GAP));
        g.fill(left + indent, y + OptionEntry.WIDGET_H - 1, left + width - resetW - ConfigUiTheme.GAP,
                y + OptionEntry.WIDGET_H, 0x40FFFFFF);
        this.header.render(g, mouseX, mouseY, partialTick);
        this.resetButton.render(g, mouseX, mouseY, partialTick);

        if (hovered && this.screen.isInList(mouseX, mouseY)) {
            if (this.header.isMouseOver(mouseX, mouseY)) {
                this.screen.offerTooltip(this.tooltip());
            } else if (this.resetButton.isMouseOver(mouseX, mouseY)) {
                this.screen.offerTooltip(List.of(BridgeSettingsScreen.tr("reset_section_tip",
                        "Reset every option in this section to its default")));
            }
        }
    }

    private List<Component> tooltip() {
        List<Component> out = new ArrayList<>();
        out.add(this.label.copy().withStyle(ChatFormatting.BOLD));
        String c = this.section.comment();
        if (c != null && !c.isBlank()) {
            for (String line : c.split("\n")) {
                out.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
            }
        }
        out.add(BridgeSettingsScreen.tr("section_count", "%s options", this.leafCount).copy().withStyle(ChatFormatting.DARK_GRAY));
        out.add((this.expanded()
                ? BridgeSettingsScreen.tr("section_collapse_hint", "Click to collapse")
                : BridgeSettingsScreen.tr("section_expand_hint", "Click to expand")).copy().withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return List.of(this.header, this.resetButton);
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
        return List.of(this.header, this.resetNarration);
    }

    /** Flat, focusable label button: marker, section name, dirty star and option count. */
    private final class HeaderButton extends AbstractButton {
        HeaderButton() {
            super(0, 0, 100, OptionEntry.WIDGET_H, Component.empty());
        }

        @Override
        public void onPress() {
            SectionHeaderEntry.this.screen.toggleSection(SectionHeaderEntry.this.section);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            Font font = Minecraft.getInstance().font;
            int x = this.getX();
            int ty = this.getY() + (this.height - 8) / 2;
            if (this.isFocused()) {
                g.renderOutline(x - 1, this.getY(), this.width + 1, this.height, 0xFFFFFFFF);
            }
            boolean open = SectionHeaderEntry.this.expanded();
            String marker = open ? "-" : "+";
            g.drawString(font, marker, x + 2, ty, ConfigUiTheme.COLOR_WARN, false);
            int tx = x + 10;
            boolean dirty = SectionHeaderEntry.this.screen.isSectionDirty(SectionHeaderEntry.this.section);
            String count = " (" + SectionHeaderEntry.this.leafCount + ")";
            int countW = font.width(count);
            int room = this.width - (tx - x) - countW - (dirty ? 8 : 0) - 2;
            String name = ConfigUiTheme.ellipsize(font, SectionHeaderEntry.this.label.getString(), Math.max(8, room));
            int color = this.isHoveredOrFocused() ? 0xFFFFFFA0 : ConfigUiTheme.COLOR_TEXT;
            int end = g.drawString(font, Component.literal(name).withStyle(ChatFormatting.BOLD), tx, ty, color, false);
            end = g.drawString(font, count, end, ty, ConfigUiTheme.COLOR_DIM, false);
            if (dirty) {
                g.drawString(font, " *", end, ty, ConfigUiTheme.COLOR_WARN, false);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            out.add(NarratedElementType.TITLE, Component.literal(SectionHeaderEntry.this.label.getString() + ", "
                    + (SectionHeaderEntry.this.expanded()
                    ? BridgeSettingsScreen.tr("expanded", "expanded").getString()
                    : BridgeSettingsScreen.tr("collapsed", "collapsed").getString())));
            if (this.active) {
                out.add(NarratedElementType.USAGE, BridgeSettingsScreen.tr("section_usage", "Press Enter to expand or collapse"));
            }
        }
    }
}
