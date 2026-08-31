package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.temog.notminelegacy.buildingbridges.compat.lso.scan.LsoBlockScanEngine;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;

/**
 * Performance work on LSO's block-influence BFS scan: an identity-keyed Block to temperature-data
 * cache and a cheap up-front rejection of the whole scan.
 *
 * <p>The whole method is handed to {@link LsoBlockScanEngine} rather than being patched in place
 * with a set of bytecode-local injections — the scan is one tightly coupled algorithm, and a single
 * readable Java class can be diffed against the Legendary Survival Lite fork's own
 * {@code BlockModifier} (the parallel vehicle for this work) line by line. The engine's output is
 * identical to LSO 2.4.6's for every reachable input; see its javadoc for what changes and what the
 * two {@code performance.*} config keys gate.
 *
 * <p>{@code remap = false} — LSO's own methods keep their source names in the shipped jar.
 * {@code getWorldInfluence} is declared on {@link BlockModifier} (it overrides
 * {@code ModifierBase}'s), so the inherited-target restriction does not apply.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6.
 */
@Mixin(value = BlockModifier.class, remap = false)
public abstract class LsoBlockModifierMixin {

    @Inject(
            method = "getWorldInfluence(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)F",
            at = @At("HEAD"),
            cancellable = true,
            require = 1)
    private void buildingbridges$replaceBlockScan(Player player, Level level, BlockPos pos, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(LsoBlockScanEngine.getWorldInfluence((BlockModifier) (Object) this, level, pos));
    }
}
