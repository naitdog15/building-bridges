package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Finds the Applied Energistics blocks the meteor site needs, by registry name only (no appeng.* import).
 * The ids were checked against AE2 15.4.11 (api/ids/AEBlockIds.java).
 *
 * Vanilla blocks the site needs (calcite, tuff, cobbled deepslate) and AE2's smooth sky stone are looked up the same way,
 * by full registry id. Each of those falls back to sky stone when missing, so a missing block never leaves a hole.
 *
 * Every block is optional on its own: a missing id just drops that feature (no cube, plain sky stone floor, no buds).
 * Only the sky stone is required, because without it there is nothing to build; the placer then answers BLOCKS_MISSING
 * and the meteor lands as plain Oh My Meteors.
 *
 * The result is cached once the sky stone resolves. While it does not resolve nothing is cached, so a lookup that ran
 * too early cannot stick.
 */
final class MeteorsAe2SiteBlocks {
    private static final String NAMESPACE = "ae2";
    private static final String VANILLA = "minecraft";

    /** Certus floor choices in AE2's order. Index 0 is the plain block (no buds above it). */
    private static final String[] CERTUS_IDS = {
            "quartz_block",
            "damaged_budding_quartz",
            "chipped_budding_quartz",
            "flawed_budding_quartz",
            "flawless_budding_quartz"
    };
    private static final String[] BUD_IDS = {"small_quartz_bud", "medium_quartz_bud", "large_quartz_bud"};

    private static volatile Resolved resolved;

    private record Resolved(BlockState skyStone, BlockState cube, List<BlockState> certus, List<BlockState> buds,
                            BlockState smoothSkyStone, BlockState calcite, BlockState tuff, BlockState cobbledDeepslate) {}

    private MeteorsAe2SiteBlocks() {}

    /** True when the sky stone exists and, if needCube, the mysterious cube too. */
    static boolean ready(boolean needCube) {
        Resolved r = get();
        return r.skyStone != null && (!needCube || r.cube != null);
    }

    /** Sky stone default state, or null when missing. */
    static BlockState skyStone() {
        return get().skyStone;
    }

    /** Mysterious cube default state, or null when missing. */
    static BlockState cube() {
        return get().cube;
    }

    /** The five certus floor states in AE2 order; an empty list when any of the five is missing. */
    static List<BlockState> certusFloorChoices() {
        return get().certus;
    }

    static boolean hasCertusFloor() {
        return !get().certus.isEmpty();
    }

    /** Small, medium and large bud with facing=up; only the ones that exist; empty when none do. */
    static List<BlockState> buds() {
        return get().buds;
    }

    /** Smooth sky stone, or plain sky stone when AE2 has no such block; null only when sky stone itself is missing. */
    static BlockState smoothSkyStone() {
        return get().smoothSkyStone;
    }

    /** Calcite (the lining round the room), or sky stone when missing. */
    static BlockState calcite() {
        return get().calcite;
    }

    /** Tuff (the under-crust), or sky stone when missing. */
    static BlockState tuff() {
        return get().tuff;
    }

    /** Cobbled deepslate (the rind and some spikes), or sky stone when missing. */
    static BlockState cobbledDeepslate() {
        return get().cobbledDeepslate;
    }

    /**
     * The block for a layer of the site. roll is MeteorsAe2SiteGeometry.roll(...), in [0, 1): it picks smooth sky stone
     * for the body mix and cobbled deepslate for spikes. ROOM and OUTSIDE have no block here (null); the room, floor and
     * buds are the placer's own code. Every answer is non-null once sky stone resolves.
     */
    static BlockState forLayer(MeteorsAe2SiteGeometry.Layer layer, double roll) {
        Resolved r = get();
        switch (layer) {
            case CALCITE:
                return r.calcite;
            case SEAL:
            case ROOT:
                return r.skyStone;
            case BODY:
                return roll < MeteorsAe2SiteGeometry.SMOOTH_SHARE ? r.smoothSkyStone : r.skyStone;
            case TUFF:
                return r.tuff;
            case RIND:
                return r.cobbledDeepslate;
            case SPIKE:
                return roll < MeteorsAe2SiteGeometry.SPIKE_DEEPSLATE_SHARE ? r.cobbledDeepslate : r.skyStone;
            default:
                return null;
        }
    }

    private static Resolved get() {
        Resolved r = resolved;
        if (r != null) {
            return r;
        }
        BlockState sky = state("sky_stone_block");
        BlockState cube = state("mysterious_cube");
        List<BlockState> certus = new ArrayList<>();
        for (String path : CERTUS_IDS) {
            BlockState s = state(path);
            if (s == null) {
                certus.clear();
                break;
            }
            certus.add(s);
        }
        List<BlockState> buds = new ArrayList<>();
        for (String path : BUD_IDS) {
            BlockState s = state(path);
            if (s != null) {
                buds.add(budUp(s));
            }
        }
        BlockState smooth = orSky(state(NAMESPACE, "smooth_sky_stone_block"), sky);
        BlockState calcite = orSky(state(VANILLA, "calcite"), sky);
        BlockState tuff = orSky(state(VANILLA, "tuff"), sky);
        BlockState cobbled = orSky(state(VANILLA, "cobbled_deepslate"), sky);
        r = new Resolved(sky, cube, Collections.unmodifiableList(certus), Collections.unmodifiableList(buds),
                smooth, calcite, tuff, cobbled);
        if (sky != null) {
            resolved = r;
        }
        return r;
    }

    /** The block, or sky stone when it is missing (null when sky stone is missing too). */
    private static BlockState orSky(BlockState block, BlockState sky) {
        return block != null ? block : sky;
    }

    /** Default state of ae2:path, or null when the id is not registered. */
    private static BlockState state(String path) {
        return state(NAMESPACE, path);
    }

    /** Default state of namespace:path (a full registry id), or null when the id is not registered. */
    private static BlockState state(String namespace, String path) {
        ResourceLocation id = new ResourceLocation(namespace, path);
        // getValue returns the default (air) for a missing id, so ask containsKey first.
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        if (block == null || block == Blocks.AIR) {
            return null;
        }
        return block.defaultBlockState();
    }

    /**
     * Sets facing=up and waterlogged=false by property NAME through the block's own state definition. AE2's bud class
     * is never referenced. A property that is missing or has an unexpected type is simply left at its default.
     */
    private static BlockState budUp(BlockState state) {
        BlockState out = state;
        Property<?> facing = state.getBlock().getStateDefinition().getProperty("facing");
        if (facing instanceof DirectionProperty dir && dir.getPossibleValues().contains(Direction.UP)) {
            out = out.setValue(dir, Direction.UP);
        }
        Property<?> wet = state.getBlock().getStateDefinition().getProperty("waterlogged");
        if (wet instanceof BooleanProperty bool) {
            out = out.setValue(bool, Boolean.FALSE);
        }
        return out;
    }
}
