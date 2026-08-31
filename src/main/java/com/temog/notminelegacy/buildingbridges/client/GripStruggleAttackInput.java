package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.CrocodilianGripSupport;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import com.temog.notminelegacy.buildingbridges.network.GripStruggleAttackPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * While the local player is riding a crocodilian (an active Alligator/Crocodile grip — the only
 * way either species ever carries a passenger, so this condition is unambiguous), every
 * attack-key press is redirected straight at the captor via {@link GripStruggleAttackPacket}
 * instead of going through normal crosshair targeting.
 *
 * <p>Reasoning: the grip seat sits ~2 blocks from the captor's center at an angle derived from its
 * own facing, well behind/below the rider's natural view — repeated fixes to the seat-position
 * jitter, stale post-grab pathing, and terrain safety that made ordinary raycasting unreliable
 * there never fully closed the gap (see the mixins this file's sibling classes reference). Since a
 * gripped player being able to fight back is core to the mechanic — not a nice-to-have — this
 * makes the hit unconditional on aim instead of chasing the geometry further.
 *
 * <p>{@link InputEvent.InteractionKeyMappingTriggered} fires client-side before Minecraft's own
 * {@code startAttack()} processes the click, and is fired purely off the key press — independent
 * of whatever (if anything) is under the crosshair, unlike {@code AttackEntityEvent} (server-side,
 * only fires when the client's raycast already resolved to a real entity). Cancelling it here
 * skips {@code startAttack()}'s own entity/block dispatch entirely (the arm still swings — that's
 * controlled separately via {@code shouldSwingHand()}, left at its default {@code true}).
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class GripStruggleAttackInput {

    private GripStruggleAttackInput() {}

    @SubscribeEvent
    public static void onAttackKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack()) return;

        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;

        Entity vehicle = player.getVehicle();
        if (!CrocodilianGripSupport.isCrocodilian(vehicle)) return;

        event.setCanceled(true);
        BuildingBridgesNetwork.CHANNEL.sendToServer(new GripStruggleAttackPacket());
    }
}
