package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.BlockPos;

/**
 * Everything the site placer decided about one AE2 meteor landing, computed once in plan() and then only read.
 * The random streams are not stored: they are re-derived from the seed, so the same seed at the same spot builds the
 * same site.
 *
 * @param centre       x, y and z of the buried body centre; the mysterious cube sits exactly here
 * @param groundY      mean Y of the top solid ground blocks around the impact (the block Y of the surface itself, not the
 *                     free block above it), lowered on rough ground; the bowl is measured from it
 * @param radius       sky stone body radius r
 * @param craterType   what fills the bowl
 * @param pureCrater   true = a clean bowl with no slumping and no rubble (AE2's 10% case)
 * @param placeCube    true = the mysterious cube is placed in the room
 * @param certusFloor  true = the room floor is the AE2 certus mix with buds, false = plain sky stone
 * @param bowlRadius   horizontal radius where the bowl meets the ground
 * @param ommSize      the Oh My Meteors size that was mapped to this site
 * @param seed         site seed
 */
public record MeteorsAe2SiteSettings(
        BlockPos centre,
        int groundY,
        float radius,
        MeteorsAe2CraterType craterType,
        boolean pureCrater,
        boolean placeCube,
        boolean certusFloor,
        int bowlRadius,
        int ommSize,
        long seed) {
}
