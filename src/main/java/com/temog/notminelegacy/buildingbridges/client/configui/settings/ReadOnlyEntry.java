package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigValues;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * READ_ONLY node, or a node the catalog marked read-only: the value as grey text, no widget, no reset.
 * Not focusable (no children); narration is still offered for screen readers when hovered.
 */
public class ReadOnlyEntry extends OptionEntry {
    private final NarratableEntry narration = new NarratableEntry() {
        @Override
        public NarrationPriority narrationPriority() {
            return NarrationPriority.HOVERED;
        }

        @Override
        public void updateNarration(NarrationElementOutput out) {
            out.add(NarratedElementType.TITLE, Component.literal(ReadOnlyEntry.this.label.getString() + ": "
                    + ReadOnlyEntry.this.valueText()));
        }
    };

    public ReadOnlyEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        this.refresh();
    }

    @Override
    protected boolean hasReset() {
        return false;
    }

    private String valueText() {
        Object v = this.value();
        if (v == null) {
            return BridgeSettingsScreen.tr("unknown", "Unknown").getString();
        }
        String s = ConfigValues.display(v);
        return s == null ? String.valueOf(v) : s;
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
    }

    @Override
    protected List<AbstractWidget> widgets() {
        return List.of();
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
    }

    @Override
    protected void renderExtras(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int room = this.widgetW + ConfigUiTheme.GAP + ConfigUiTheme.RESET_W;
        String s = ConfigUiTheme.ellipsize(font(), this.valueText(), room);
        g.drawString(font(), s, this.widgetX, this.widgetY + (WIDGET_H - 8) / 2, ConfigUiTheme.COLOR_DIM, false);
    }

    @Override
    protected boolean drawsInvalidFrame() {
        return false;
    }

    @Override
    @Nullable
    protected List<Component> widgetTooltip() {
        return List.of(Component.literal(this.valueText()), this.screen.readOnlyReason(this.node));
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
        return List.of(this.narration);
    }
}
