package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.ToggleSwitchButton;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigNode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/** BOOL option: a toggle switch plus an On/Off word. The click flips the draft value (never the widget's own state). */
public class BoolOptionEntry extends OptionEntry {
    static final int SWITCH_W = 30;
    static final int SWITCH_H = 16;

    private final ToggleSwitchButton toggle;

    public BoolOptionEntry(BridgeSettingsScreen screen, ConfigNode node, int depth) {
        super(screen, node, depth);
        Object v = this.value();
        this.toggle = new ToggleSwitchButton(0, 0, SWITCH_W, SWITCH_H, Boolean.TRUE.equals(v), ignored -> this.onToggle());
        this.toggle.setLabel(this.label);
        this.refresh();
    }

    private void onToggle() {
        if (!this.editable) {
            this.refresh();
            return;
        }
        Object v = this.value();
        if (!(v instanceof Boolean b)) {
            this.refresh();
            return;
        }
        this.screen.draft().set(this.key, !b);
        this.screen.onValueChanged(this.key);
    }

    @Override
    protected void refreshWidget(@Nullable Object v) {
        this.toggle.setValue(Boolean.TRUE.equals(v));
        this.toggle.setMixed(false);
        this.toggle.active = this.editable && v instanceof Boolean;
    }

    @Override
    protected List<AbstractWidget> widgets() {
        return List.of(this.toggle);
    }

    @Override
    protected void layoutWidgets(int x, int y, int w, int h) {
        this.toggle.setX(x);
        this.toggle.setY(y + (h - SWITCH_H) / 2);
    }

    @Override
    protected void renderExtras(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Object v = this.value();
        if (v instanceof Boolean) {
            return; // the switch draws ON/OFF itself
        }
        Component word = BridgeSettingsScreen.tr("unknown", "Unknown");
        int x = this.widgetX + SWITCH_W + ConfigUiTheme.GAP;
        int room = this.widgetW - SWITCH_W - ConfigUiTheme.GAP;
        if (room > 8) {
            String s = ConfigUiTheme.ellipsize(font(), word.getString(), room);
            g.drawString(font(), s, x, this.widgetY + (WIDGET_H - 8) / 2, ConfigUiTheme.COLOR_DIM, false);
        }
    }

    @Override
    protected boolean drawsInvalidFrame() {
        return true;
    }
}
