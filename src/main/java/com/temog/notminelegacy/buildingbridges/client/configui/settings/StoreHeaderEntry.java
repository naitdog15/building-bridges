package com.temog.notminelegacy.buildingbridges.client.configui.settings;

import com.temog.notminelegacy.buildingbridges.client.configui.widget.ConfigUiTheme;
import com.temog.notminelegacy.buildingbridges.configui.model.StoreSide;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/**
 * Header naming one config store: side ("Server" or "This client"), the file, and an "Unavailable" badge.
 * Shown when a bridge has more than one scope, and always for an unavailable store. Not focusable.
 */
public class StoreHeaderEntry extends SettingsListWidget.Entry {
    private final BridgeSettingsScreen screen;
    private final String storeId;
    private final boolean available;
    private final StoreSide side;
    private final String file;

    public StoreHeaderEntry(BridgeSettingsScreen screen, String storeId, boolean available) {
        this.screen = screen;
        this.storeId = storeId == null ? "" : storeId;
        this.available = available;
        this.side = screen.sideOf(this.storeId);
        this.file = screen.displayFile(this.storeId);
    }

    @Override
    public Object identity() {
        return "store:" + this.storeId;
    }

    private Component sideText() {
        return this.side == StoreSide.CLIENT
                ? BridgeSettingsScreen.trC1("buildingbridges.configui.badge.client", "This client")
                : BridgeSettingsScreen.trC1("buildingbridges.configui.badge.server", "Server");
    }

    @Override
    public void render(GuiGraphics g, int index, int top, int left, int width, int height, int mouseX, int mouseY,
                       boolean hovered, float partialTick) {
        Font font = Minecraft.getInstance().font;
        int y = top + (Math.max(height, OptionEntry.WIDGET_H) - 8) / 2;
        g.fill(left - 2, top - 1, left + width + 2, top + height + 1, 0x50000000);
        int x = left + 2;
        String side = this.sideText().getString();
        x = g.drawString(font, side, x, y, this.side == StoreSide.CLIENT ? ConfigUiTheme.COLOR_MIXED : ConfigUiTheme.COLOR_ON, false);
        x += ConfigUiTheme.GAP * 2;
        int right = left + width - 2;
        String unavailable = this.available ? null
                : BridgeSettingsScreen.tr("store_unavailable", "Unavailable on this client").getString();
        int unW = unavailable == null ? 0 : font.width(unavailable) + ConfigUiTheme.GAP * 2;
        if (unavailable != null && unW > right - x) {
            unavailable = ConfigUiTheme.ellipsize(font, unavailable, Math.max(0, right - x));
            unW = font.width(unavailable);
        }
        int fileRoom = right - x - unW;
        if (fileRoom > 12) {
            x = g.drawString(font, ConfigUiTheme.ellipsize(font, this.file, fileRoom), x, y, ConfigUiTheme.COLOR_DIM, false);
            x += ConfigUiTheme.GAP * 2;
        }
        if (unavailable != null) {
            g.drawString(font, unavailable, right - font.width(unavailable), y, ConfigUiTheme.COLOR_WARN, false);
        }
        if (hovered && this.screen.isInList(mouseX, mouseY)) {
            List<Component> tip = new ArrayList<>();
            tip.add(this.sideText());
            tip.add(Component.literal(this.file).withStyle(ChatFormatting.GRAY));
            if (!this.available) {
                tip.add(BridgeSettingsScreen.tr("store_unavailable_tip",
                        "This config file is not loaded here, or the server's version differs from this client's.")
                        .copy().withStyle(ChatFormatting.YELLOW));
            }
            this.screen.offerTooltip(tip);
        }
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
