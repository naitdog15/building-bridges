package com.temog.notminelegacy.buildingbridges.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * Invisible marker placed in the back wall of every generated bear den.
 * Bears scan for this block in {@code finalizeSpawn} to anchor their home territory.
 *
 * Appears as stone (model/texture delegates to stone via blockstate JSON).
 * No item form — worldgen-only placement.
 */
public class BearDenMarkerBlock extends Block {
    public BearDenMarkerBlock(BlockBehaviour.Properties props) {
        super(props);
    }
}
