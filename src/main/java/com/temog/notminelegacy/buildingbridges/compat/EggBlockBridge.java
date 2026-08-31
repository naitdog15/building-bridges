package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Treats AM's crocodile/caiman egg blocks and Naturalist's alligator egg block as one family
 * for cross-species behaviour that needs to ask "is there any reptile nest near here", without
 * a compile-time reference to either mod's block classes.
 *
 * <p>Deliberately a registry-key lookup rather than a hard class/field reference: all three egg
 * block types are shared, per-mob, own-hatch logic (AM's {@code BlockReptileEgg}, Naturalist's
 * {@code AlligatorEggBlock}) that this bridge never touches — it only reads "is a block of one
 * of these types present nearby", the same generalization of Naturalist's own native
 * 5x5x5-box-around-the-target-entity nest-defense predicate, just widened across all three IDs
 * instead of one. {@link ForgeRegistries#BLOCKS} returns {@code null}-equivalent (AIR) for an
 * unresolvable ID, so a missing owning mod resolves to "that egg type never matches" with zero
 * {@code ModList} check needed.
 */
public final class EggBlockBridge {

    private static final ResourceLocation CROCODILE_EGG_ID = new ResourceLocation("alexsmobs", "crocodile_egg");
    private static final ResourceLocation CAIMAN_EGG_ID     = new ResourceLocation("alexsmobs", "caiman_egg");
    private static final ResourceLocation ALLIGATOR_EGG_ID  = new ResourceLocation("naturalist", "alligator_egg");

    @Nullable private static List<Block> RESOLVED;

    private EggBlockBridge() {}

    private static List<Block> resolved() {
        if (RESOLVED == null) {
            List<Block> blocks = new ArrayList<>();
            addIfPresent(blocks, CROCODILE_EGG_ID);
            addIfPresent(blocks, CAIMAN_EGG_ID);
            addIfPresent(blocks, ALLIGATOR_EGG_ID);
            RESOLVED = blocks;
        }
        return RESOLVED;
    }

    private static void addIfPresent(List<Block> out, ResourceLocation id) {
        if (ForgeRegistries.BLOCKS.containsKey(id)) {
            out.add(ForgeRegistries.BLOCKS.getValue(id));
        }
    }

    /** True if any of the three reptile egg block types is within {@code halfExtent} blocks of {@code center} on every axis. */
    public static boolean isAnyReptileEggNearby(Level level, BlockPos center, int halfExtent) {
        return findNearestReptileEgg(level, center, halfExtent) != null;
    }

    /**
     * Nearest reptile egg block within {@code radius} blocks (cube search, not sphere — matches
     * Naturalist's own native {@code BlockPos.betweenClosed(offset(-2..2))} nest-detection shape),
     * or {@code null} if none is in range or no owning mod is loaded.
     */
    @Nullable
    public static BlockPos findNearestReptileEgg(Level level, BlockPos center, int radius) {
        List<Block> types = resolved();
        if (types.isEmpty()) return null;

        BlockPos nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-radius, -radius, -radius),
                center.offset(radius, radius, radius))) {
            if (types.contains(level.getBlockState(pos).getBlock())) {
                double distSq = pos.distSqr(center);
                if (distSq < nearestDistSq) {
                    nearestDistSq = distSq;
                    nearest = pos.immutable();
                }
            }
        }
        return nearest;
    }
}
