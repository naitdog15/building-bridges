package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.remnantstars.core.item.MagicBoomerangItem;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import org.violetmoon.quark.content.tools.item.PickarangItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;

/**
 * Renders the Pickarang charge meter HUD overlay, mirroring
 * {@code remnantstars/core/client/BoomerangChargeOverlay} pixel-for-pixel (same zone math, same
 * constants) so both weapons show an identical charge bar. Item-gated on the held/using stack
 * being a {@link PickarangItem}.
 *
 * <p>Uses a distinct overlay id ({@code "pickarang_charge"}) since Forge overlay ids must be
 * unique — {@code "boomerang_charge"} is already taken by the Magic Boomerang's own overlay.
 *
 * <p>Registered manually (not via {@code @Mod.EventBusSubscriber}) from
 * {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}'s Quark-gated, client-only
 * setup — {@link PickarangItem} only resolves when Quark is present, so this class must never be
 * loaded when it isn't.
 */
public final class QuarkPickarangChargeOverlay {

    private QuarkPickarangChargeOverlay() {}

    public static void registerOverlay(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.CROSSHAIR.id(), "pickarang_charge",
                (forgeGui, guiGraphics, partialTick, screenWidth, screenHeight) ->
                        renderPickarangCharge(guiGraphics, screenWidth, screenHeight));
    }

    private static void renderPickarangCharge(GuiGraphics guiGraphics, int screenWidth, int screenHeight) {
        if (!QuarkPickarangFeelToggle.onShared()) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;

        if (player == null || minecraft.options.hideGui) {
            return;
        }

        // Check if player is using a Pickarang
        ItemStack useItem = player.getUseItem();
        if (useItem.isEmpty() || !(useItem.getItem() instanceof PickarangItem)) {
            return;
        }

        // Calculate charge progress
        int useDuration = useItem.getUseDuration() - player.getUseItemRemainingTicks();
        float chargeProgress = getChargeProgress(useDuration);

        // Calculate the quality zone indicators (reuses the boomerang's own public constants so
        // both bars show identical zones)
        float perfectStart = (float) MagicBoomerangItem.PERFECT_CHARGE_TIME * (1.0f - MagicBoomerangItem.PERFECT_WINDOW) / MagicBoomerangItem.OVERTHROW_TIME;
        float perfectEnd = (float) MagicBoomerangItem.PERFECT_CHARGE_TIME * (1.0f + MagicBoomerangItem.PERFECT_WINDOW) / MagicBoomerangItem.OVERTHROW_TIME;

        // Position: below crosshair (like attack indicator)
        int centerX = screenWidth / 2;
        int centerY = screenHeight / 2;

        // Meter dimensions (thin, Minecraft-style sweep bar)
        int meterWidth = 16;
        int meterHeight = 2;
        int meterX = centerX - meterWidth / 2;
        int meterY = centerY + 12;

        // Draw meter background and border
        guiGraphics.fill(meterX - 1, meterY - 1, meterX + meterWidth + 1, meterY + meterHeight + 1, 0x66000000);
        guiGraphics.fill(meterX, meterY, meterX + meterWidth, meterY + meterHeight, 0xFF3A3A3A);

        // Draw zone underlay (subtle colors)
        int perfectStartPx = (int) (meterWidth * perfectStart);
        int perfectEndPx = (int) (meterWidth * Math.min(perfectEnd, 1.0f));
        guiGraphics.fill(meterX, meterY, meterX + perfectStartPx, meterY + meterHeight, 0x338C8C4D); // underthrow
        guiGraphics.fill(meterX + perfectStartPx, meterY, meterX + perfectEndPx, meterY + meterHeight, 0x334D8C4D); // perfect
        if (perfectEnd < 1.0f) {
            guiGraphics.fill(meterX + perfectEndPx, meterY, meterX + meterWidth, meterY + meterHeight, 0x338C4D4D); // overthrow
        }

        // Draw the charge fill (like sweeping/attack bar)
        int fillWidth = (int) (meterWidth * Math.min(chargeProgress, 1.0f));
        int fillColor = getIndicatorColor(chargeProgress, perfectStart, perfectEnd);
        if (fillWidth > 0) {
            guiGraphics.fill(meterX, meterY, meterX + fillWidth, meterY + meterHeight, fillColor);
        }

        // If overcharging, show a pulsing warning border
        if (chargeProgress > 1.0f) {
            float pulse = (float) (0.5 + 0.5 * Math.sin(useDuration * 0.3));
            int alpha = (int) (pulse * 255);
            int warningColor = (alpha << 24) | 0xFF0000;
            guiGraphics.fill(meterX - 2, meterY - 2, meterX + meterWidth + 2, meterY + meterHeight + 2, warningColor);
        }
    }

    /**
     * Get charge progress as a ratio (0.0 to 1.0+)
     * Returns values > 1.0 for overthrow indication
     */
    private static float getChargeProgress(int useDuration) {
        return (float) useDuration / MagicBoomerangItem.OVERTHROW_TIME;
    }

    /**
     * Get indicator color based on current position
     */
    private static int getIndicatorColor(float progress, float perfectStart, float perfectEnd) {
        if (progress > 1.0f) {
            // Overthrowing - red
            return 0xFFFF0000;
        } else if (progress >= perfectStart && progress <= perfectEnd) {
            // Perfect zone - bright green
            return 0xFF00FF00;
        } else if (progress < perfectStart) {
            // Underthrow - yellow
            return 0xFFFFFF00;
        } else {
            // Between perfect and overthrow - orange
            return 0xFFFF8800;
        }
    }
}
