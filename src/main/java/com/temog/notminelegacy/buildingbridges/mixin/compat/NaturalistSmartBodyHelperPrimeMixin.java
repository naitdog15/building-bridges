package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;

/**
 * Fix for Naturalist's {@code SmartBodyHelper} (the body-rotation control returned by {@code createBodyControl} of
 * alligator, bear, boar, butterfly, deer, duck, elephant, firefly, giraffe, hippo, lion, lizard, moose, rhino, snail,
 * tortoise, vulture, zebra; javap of naturalist-5.0pre5). Its {@code clientTick} (run on both sides by
 * {@code Mob.tickHeadTurn}) keeps a 10-entry position history created as {@code new double[10]} (all zero) and
 * treats {@code mean(hist[0..5)) - mean(hist[5..10))} as the movement: for the first ticks after the entity object is
 * created that "movement" is the mob's absolute world position, so the helper turns BOTH {@code yBodyRot} (lag 0.3,
 * up to 45 degrees per tick) and {@code yHeadRot} toward a junk direction. For a sleeping mob the server head never
 * changes again (look goals blocked, {@code SleepFacingLock}), so no head packet corrects it and a player who walks
 * into range of an already sleeping lion / lizard / deer sees it turned for the whole nap (facing play-test
 * 2026-11-07: client 34.6-36.45 against server 109.5 / 55-96).
 *
 * <p>Fix: on the helper's first tick fill the history with the current position, so the first deltas are real (0
 * for a mob standing still) and nothing is rotated. Gated by {@code holdFacingWhileAsleep} (read once, at that first
 * tick; on a dedicated-server client this is the client's own copy of the COMMON file, default true).
 *
 * <p>{@code clientTick} overrides vanilla {@code BodyRotationControl.clientTick} (SRG {@code m_8121_}, from
 * {@code mcp_config-1.20.1 joined.tsrg}): readable name for the deobf dev jar, SRG for the production jar, both with
 * {@code remap = false}. Shadowed fields are Naturalist's own (never obfuscated). {@code @Pseudo}, string target,
 * {@code require = 0}: a miss leaves Naturalist unchanged. Gated by the {@code Naturalist*} prefix catch-all in
 * {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.core.ai.navigation.SmartBodyHelper", remap = false)
public abstract class NaturalistSmartBodyHelperPrimeMixin {

    @Shadow(remap = false)
    @Final
    private double[] histPosX;

    @Shadow(remap = false)
    @Final
    private double[] histPosZ;

    @Shadow(remap = false)
    @Final
    protected Mob entity;

    @Unique
    private boolean bb$historyPrimed;

    @Inject(method = {"clientTick", "m_8121_"}, remap = false, require = 0, at = @At("HEAD"))
    private void bb$primeHistory(CallbackInfo ci) {
        if (this.bb$historyPrimed) {
            return;
        }
        this.bb$historyPrimed = true; // decided once: a later prime would hide real movement for 10 ticks
        if (this.entity == null || this.histPosX == null || this.histPosZ == null
                || !AmNatSleepConfig.bridgeEnabledMirrored() || !AmNatSleepConfig.holdFacingWhileAsleep()) {
            return;
        }
        Arrays.fill(this.histPosX, this.entity.getX());
        Arrays.fill(this.histPosZ, this.entity.getZ());
    }
}
