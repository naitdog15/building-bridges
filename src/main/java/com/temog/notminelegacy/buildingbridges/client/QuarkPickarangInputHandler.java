package com.temog.notminelegacy.buildingbridges.client;

import org.lwjgl.glfw.GLFW;

import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import org.violetmoon.quark.content.tools.item.PickarangItem;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Handles LMB input to cancel Pickarang charging, mirroring
 * {@code remnantstars/core/client/BoomerangInputHandler}. When the player is charging a Pickarang
 * and presses attack (LMB), the charge is cancelled without throwing.
 *
 * <p>Registered manually (not via {@code @Mod.EventBusSubscriber}) from
 * {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}'s Quark-gated, client-only
 * setup — {@link PickarangItem} only resolves when Quark is present, so this class must never be
 * loaded when it isn't.
 */
public final class QuarkPickarangInputHandler {

    private QuarkPickarangInputHandler() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(QuarkPickarangInputHandler.class);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouseInput(InputEvent.MouseButton.Pre event) {
        // Master switch off: no charge, so nothing to cancel (client reads the server's mirrored value).
        if (!QuarkPickarangFeelToggle.onShared()) {
            return;
        }

        // Only handle left mouse button press
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;

        if (player == null || mc.screen != null) {
            return;
        }

        // Check if player is currently using a Pickarang
        ItemStack usingItem = player.getUseItem();
        if (!usingItem.isEmpty() && usingItem.getItem() instanceof PickarangItem) {
            // Cancel the charge by stopping item use
            player.stopUsingItem();
            event.setCanceled(true);
        }
    }
}
