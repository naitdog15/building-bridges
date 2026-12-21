package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * "You have N unsaved changes" with Save, Discard and Keep editing. Save and Discard run the callbacks, which own
 * navigation; Keep editing (and Esc) return to the parent screen unchanged.
 */
public class UnsavedChangesScreen extends Screen {
    private final Screen parent;
    private final int dirtyCount;
    private final Runnable onSave;
    private final Runnable onDiscard;
    private MultiLineLabel message = MultiLineLabel.EMPTY;
    private boolean acted;

    public UnsavedChangesScreen(Screen parent, int dirtyCount, @Nullable Runnable onSave, @Nullable Runnable onDiscard) {
        super(tr("title", "Unsaved changes"));
        this.parent = parent;
        this.dirtyCount = Math.max(0, dirtyCount);
        this.onSave = onSave == null ? () -> { } : onSave;
        this.onDiscard = onDiscard == null ? () -> { } : onDiscard;
    }

    private static Component tr(String suffix, String english, Object... args) {
        return BridgeSettingsScreen.trC1("buildingbridges.configui.unsaved." + suffix, english, args);
    }

    @Override
    protected void init() {
        int cw = ConfigUiTheme.contentWidth(this.width);
        Component text = this.dirtyCount == 1
                ? tr("message_one", "You have 1 unsaved change.")
                : tr("message", "You have %s unsaved changes.", this.dirtyCount);
        this.message = MultiLineLabel.create(this.font, text, Math.max(100, cw - 20));
        int bw = Math.min(200, cw);
        int x = (this.width - bw) / 2;
        int lines = this.message.getLineCount();
        int blockH = 12 + lines * 10 + 12 + 3 * 24;
        int y = Math.max(8, (this.height - blockH) / 2) + 12 + lines * 10 + 12;
        this.addRenderableWidget(Button.builder(
                BridgeSettingsScreen.trC1("buildingbridges.configui.common.save", "Save"), b -> this.act(this.onSave))
                .bounds(x, y, bw, 20).build());
        this.addRenderableWidget(Button.builder(
                BridgeSettingsScreen.trC1("buildingbridges.configui.common.discard", "Discard"), b -> this.act(this.onDiscard))
                .bounds(x, y + 24, bw, 20).build());
        this.addRenderableWidget(Button.builder(
                BridgeSettingsScreen.trC1("buildingbridges.configui.common.keep_editing", "Keep editing"), b -> this.keepEditing())
                .bounds(x, y + 48, bw, 20).build());
    }

    private void act(Runnable r) {
        if (this.acted) {
            return;
        }
        this.acted = true;
        r.run();
    }

    private void keepEditing() {
        if (this.acted) {
            return;
        }
        this.acted = true;
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }

    @Override
    public void onClose() {
        this.keepEditing();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        int lines = this.message.getLineCount();
        int blockH = 12 + lines * 10 + 12 + 3 * 24;
        int top = Math.max(8, (this.height - blockH) / 2);
        g.drawCenteredString(this.font, this.title.copy().withStyle(ChatFormatting.BOLD), this.width / 2, top,
                ConfigUiTheme.COLOR_TEXT);
        this.message.renderCentered(g, this.width / 2, top + 12, 10, ConfigUiTheme.COLOR_DIM);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return this.parent == null || this.parent.isPauseScreen();
    }
}
