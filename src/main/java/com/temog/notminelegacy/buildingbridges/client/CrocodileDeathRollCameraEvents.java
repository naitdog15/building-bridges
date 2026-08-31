package com.temog.notminelegacy.buildingbridges.client;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CrocodileDeathRollMath;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Crocodile-only: rolls the local player's own first-person camera to match a death-rolling
 * Crocodile's grip, so the player <i>feels</i> the tumble from their own POV — not just watches
 * their own body tumble in third person (that's {@code CrocodileDeathRollSpinMixin}, which this
 * class deliberately does not duplicate; see its class doc for why the two are mutually exclusive
 * by view mode instead of stacking).
 *
 * <p>Uses Forge's {@code ViewportEvent.ComputeCameraAngles} — fired every frame from
 * {@code GameRenderer.renderLevel()} specifically so mods can add camera roll (see its own javadoc:
 * "can be used to alter the player's view for different effects, such as applying roll") — rather
 * than a mixin. No {@code LivingEntityRenderer} involvement here at all: this only ever touches
 * {@code Minecraft.getInstance().player}'s own camera, matching this project's established
 * {@code MinecartClientEvents.CameraShake} pattern for the same event.
 *
 * <p>Reuses {@code CrocodileDeathRollMath} (shared with the model-roll mixin) for the angle, so the
 * camera spin's speed and phase can never drift from the model's. Same sign convention
 * ({@code -angle}) as the model roll, since a rigidly-gripped victim's head rolls the same physical
 * direction as the rest of their body — if it reads backwards in-game, flip this sign alongside the
 * model's (see that class's own note).
 *
 * <p>Registered unconditionally (no {@code alexsmobs}-presence gate): unlike a mixin, a plain event
 * subscriber referencing a compile-time-only-optional mod class is safe to always register — the
 * {@code instanceof EntityCrocodile} check below simply never matches when the mod isn't loaded,
 * since no instances of that type can exist.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class CrocodileDeathRollCameraEvents {

    private CrocodileDeathRollCameraEvents() {}

    @SubscribeEvent
    public static void onCameraSetup(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType() != CameraType.FIRST_PERSON) return;

        LocalPlayer player = mc.player;
        if (player == null) return;

        EntityCrocodile croc = CrocodileDeathRollMath.deathRollMountOf(player);
        if (croc == null) return;

        float angle = CrocodileDeathRollMath.rollDegrees(croc, (float) event.getPartialTick());
        event.setRoll(event.getRoll() - angle);
    }
}
