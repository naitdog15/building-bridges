package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The rubble tables of an AE2 meteor site, copied from Applied Energistics' default Fallout class (same probabilities,
 * same order of tests, vanilla blocks only). "Fall" blocks are dropped on top of the ground in a ring around the bowl;
 * "inset" blocks replace pitted surface blocks (the tables include sky stone chunks and air holes).
 *
 * RETIRED 2026-11-21 (ruling R8): the site placer no longer lays rubble or pits, so nothing calls these methods. The class
 * and its Table enum stay because the plan's Profile still names a table, and the config keys that fed it stay inert.
 *
 * The table is chosen by the profile (MeteorsAe2SitePlacer.chooseProfile). Only DEFAULT exists today because the site
 * is biome-blind; a later biome-aware mode would add entries here and nothing else in the placer changes.
 */
final class MeteorsAe2Fallout {
    /** Which rubble table a site uses. */
    enum Table {
        DEFAULT
    }

    private MeteorsAe2Fallout() {}

    /** Rubble block for the ring: 10% stone, 10% cobblestone, 10% dirt, 70% gravel. */
    static BlockState randomFall(RandomSource random) {
        float a = random.nextFloat();
        if (a > 0.9f) {
            return Blocks.STONE.defaultBlockState();
        } else if (a > 0.8f) {
            return Blocks.COBBLESTONE.defaultBlockState();
        } else if (a > 0.7f) {
            return Blocks.DIRT.defaultBlockState();
        }
        return Blocks.GRAVEL.defaultBlockState();
    }

    /**
     * Replacement for a pitted surface block: 10% cobblestone, 10% stone, 10% grass block, 10% sky stone,
     * 10% gravel, 50% air.
     */
    static BlockState randomInset(RandomSource random, BlockState skyStone) {
        float a = random.nextFloat();
        if (a > 0.9f) {
            return Blocks.COBBLESTONE.defaultBlockState();
        } else if (a > 0.8f) {
            return Blocks.STONE.defaultBlockState();
        } else if (a > 0.7f) {
            return Blocks.GRASS_BLOCK.defaultBlockState();
        } else if (a > 0.6f) {
            return skyStone;
        } else if (a > 0.5f) {
            return Blocks.GRAVEL.defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }

    static BlockState randomFall(Table table, RandomSource random) {
        return randomFall(random);
    }

    static BlockState randomInset(Table table, RandomSource random, BlockState skyStone) {
        return randomInset(random, skyStone);
    }
}
