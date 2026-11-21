package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * The Applied Energistics blocks the Sky Ward needs (sky chest and the Star Lens sky stone set), found by registry id
 * with a containsKey guard so a missing id is silently skipped. Ids checked against AE2 15.4.11. No AE2 import.
 */
final class MeteorWardBlocks {
    private static final String NAMESPACE = "ae2";

    /** Star Lens highlight set (missing ids are dropped). */
    static final List<String> LENS_PATHS = List.of(
            "sky_stone_block", "smooth_sky_stone_block", "sky_stone_brick", "sky_stone_small_brick", "sky_stone_tank",
            "mysterious_cube", "damaged_budding_quartz", "chipped_budding_quartz", "flawed_budding_quartz",
            "flawless_budding_quartz", "quartz_block", "small_quartz_bud", "medium_quartz_bud", "large_quartz_bud",
            "quartz_cluster", "sky_stone_chest", "smooth_sky_stone_chest");

    private MeteorWardBlocks() {}

    /** The registered ae2:path block, or null when the id is missing. */
    static Block ae2(String path) {
        ResourceLocation id = new ResourceLocation(NAMESPACE, path);
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        Block b = ForgeRegistries.BLOCKS.getValue(id);
        return b == null || b == Blocks.AIR ? null : b;
    }

    /** The lens blocks that exist in this AE2. */
    static List<Block> lensBlocks() {
        List<Block> out = new ArrayList<>();
        for (String path : LENS_PATHS) {
            Block b = ae2(path);
            if (b != null) {
                out.add(b);
            }
        }
        return out;
    }
}
