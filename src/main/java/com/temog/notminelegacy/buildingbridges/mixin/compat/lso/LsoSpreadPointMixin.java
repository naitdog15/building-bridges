package com.temog.notminelegacy.buildingbridges.mixin.compat.lso;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.temog.notminelegacy.buildingbridges.compat.lso.scan.BbSpreadPointBlockState;

import net.minecraft.world.level.block.state.BlockState;

import sfiomn.legendarysurvivaloverhaul.util.SpreadPoint;

/**
 * Duck-interface accessor exposing the {@link BlockState} that {@link SpreadPoint} already captured
 * in its constructor, so the block scan can reuse it instead of paying a second
 * {@code Level#getBlockState} per visited node.
 *
 * <p>{@code remap = false} — LSO's own members keep their source names in the shipped jar.
 *
 * <p>Gated in {@code BuildingBridgesMixinPlugin} on LSO 2.4.6.
 */
@Mixin(value = SpreadPoint.class, remap = false)
public abstract class LsoSpreadPointMixin implements BbSpreadPointBlockState {

    @Shadow @Final private BlockState blockState;

    @Override
    public BlockState buildingbridges$capturedBlockState() {
        return this.blockState;
    }
}
