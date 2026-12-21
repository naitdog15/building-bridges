package com.temog.notminelegacy.buildingbridges.client.configui.widget;

import com.temog.notminelegacy.buildingbridges.client.configui.ConfigUiIcons;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A vanilla 20x20 button that shows an item icon instead of text. The tooltip text doubles as the narration message.
 */
public class IconButton extends Button {
    private final ItemStack icon;

    protected IconButton(int x, int y, int w, int h, ItemStack icon, Component message, OnPress onPress) {
        super(x, y, w, h, message == null ? Component.empty() : message, onPress, DEFAULT_NARRATION);
        this.icon = icon == null ? ItemStack.EMPTY : icon;
    }

    public static IconButton item(int x, int y, String itemId, Component tooltip, Button.OnPress onPress) {
        IconButton b = new IconButton(x, y, 20, 20, ConfigUiIcons.stack(itemId), tooltip, onPress);
        if (tooltip != null) b.setTooltip(Tooltip.create(tooltip));
        return b;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(g, mouseX, mouseY, partialTick);
        if (icon.isEmpty()) return;
        int ix = getX() + (getWidth() - 16) / 2;
        int iy = getY() + (getHeight() - 16) / 2;
        g.renderItem(icon, ix, iy);
    }

    /** The icon replaces the text label. */
    @Override
    public void renderString(GuiGraphics g, Font font, int color) {
    }
}
