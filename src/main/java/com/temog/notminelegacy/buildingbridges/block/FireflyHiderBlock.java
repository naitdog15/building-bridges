package com.temog.notminelegacy.buildingbridges.block;

import com.temog.notminelegacy.buildingbridges.events.FireflyBushEjection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Variants of VanillaBackport's firefly_bush themed after tall_grass and
 * dead_bush. Native random ticking lets us roll the night-ejection chance
 * directly on the block, without scanning loaded chunks via a tick event.
 */
public class FireflyHiderBlock extends BushBlock {

    public FireflyHiderBlock(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isRandomlyTicking(BlockState state) {
        return true;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        FireflyBushEjection.tryNightEjectFromBlock(level, pos, random);
    }
}
