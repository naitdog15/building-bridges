package com.temog.notminelegacy.buildingbridges.compat.lso.scan;

import net.minecraft.world.level.block.state.BlockState;

/**
 * BuildingBridges-owned duck interface implemented onto LSO's {@code SpreadPoint} by
 * {@code LsoSpreadPointMixin}, exposing the {@link BlockState} that {@code SpreadPoint}'s
 * constructor already captured into a private field.
 *
 * <p>Without it the block scan pays a second {@code Level#getBlockState} for every visited node
 * (once in the constructor, once when the node's temperature is resolved) — the single largest
 * repeated cost in the scan.
 *
 * <p>Deliberately free of LSO imports so it is safe to classload unconditionally; only the mixin
 * and {@link LsoBlockScanEngine} reference it, and both are gated on LSO being present.
 */
public interface BbSpreadPointBlockState {

    /** The block state captured when the spread point was constructed. */
    BlockState buildingbridges$capturedBlockState();
}
