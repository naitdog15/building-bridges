package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemHandlerHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Places the tribute chest and fills it. The chest stands on the top can-see-sky cell of the landing column (or the
 * nearest column within three blocks that has one), is {@code ae2:sky_stone_chest} when AE2 is loaded and
 * {@code minecraft:chest} otherwise, and is filled through the Forge item handler capability so no AE2 class is
 * referenced. Items that do not fit are dropped next to the chest. A job whose chunk is not loaded stays pending.
 * When the landing column is water or lava the chest goes on the nearest solid shore column (16 blocks for water,
 * 32 for lava, loaded chunks only; ice is solid), see {@link MeteorWardColumns}. No shore over water: the items are
 * dropped on the surface. No shore over lava: the job expires. Every path finishes the job; nothing retries.
 */
final class MeteorWardChests {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");
    /** Horizontal distance within which a later drop is merged into an existing tribute chest. */
    private static final int MERGE_RADIUS = 6;
    private static final int SEARCH_RADIUS = 3;

    private MeteorWardChests() {}

    /** The block used for the chest: the AE2 Sky Chest when present, else the vanilla chest. */
    static Block chestBlock() {
        if (MeteorWardGate.ae2()) {
            Block b = MeteorWardBlocks.ae2("sky_stone_chest");
            if (b != null) {
                return b;
            }
        }
        return Blocks.CHEST;
    }

    /**
     * Tries to finish a job. True when it is done (chest placed, merged, or items dropped) and the job can go;
     * false when the column is not loaded yet.
     */
    static boolean tryComplete(ServerLevel level, MeteorWardData data, MeteorWardData.Job job) {
        if (!level.hasChunk(job.x >> 4, job.z >> 4)) {
            return false;
        }
        String dim = level.dimension().location().toString();
        Block block = chestBlock();

        // Merge into a chest of this module that is already close by.
        for (Iterator<MeteorWardData.Chest> it = new ArrayList<>(data.chests).iterator(); it.hasNext(); ) {
            MeteorWardData.Chest c = it.next();
            if (!c.dim().equals(dim)
                    || Math.abs(c.pos().getX() - job.x) > MERGE_RADIUS || Math.abs(c.pos().getZ() - job.z) > MERGE_RADIUS) {
                continue;
            }
            if (!level.hasChunkAt(c.pos())) {
                continue;
            }
            if (level.getBlockState(c.pos()).getBlock() != block) {
                data.forgetChest(c);
                continue;
            }
            List<ItemStack> rest = insert(level, c.pos(), job.stacks);
            dropAll(level, c.pos().above(), rest);
            return true;
        }

        BlockPos pos = findChestPos(level, job.x, job.z);
        if (pos == null) {
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(job.x, 0, job.z));
            MeteorWardColumns.Surface landing = classify(level, job.x, job.z);
            MeteorWardColumns.Result r = MeteorWardColumns.decide(landing, (cx, cz) -> classify(level, cx, cz), job.x, job.z);
            switch (r.kind()) {
                case SHORE_CHEST -> {
                    pos = findChestPos(level, r.x(), r.z(), 0);
                    if (pos != null) {
                        LOGGER.info("[BuildingBridges] Sky Ward: {} at {} {} in {}, tribute chest on the shore at {}", landing, job.x, job.z, dim, pos);
                    }
                }
                case DROP_ON_WATER -> {
                    LOGGER.info("[BuildingBridges] Sky Ward: water at {} {} in {} with no shore within {} blocks, dropping the tribute on the surface", job.x, job.z, dim, MeteorWardColumns.WATER_RADIUS);
                    dropAll(level, ground, job.stacks);
                    return true;
                }
                case EXPIRE -> {
                    LOGGER.info("[BuildingBridges] Sky Ward: lava at {} {} in {} with no solid column within {} blocks, the tribute expires (no chest)", job.x, job.z, dim, MeteorWardColumns.LAVA_RADIUS);
                    return true;
                }
                default -> { }
            }
            if (pos == null) {
                LOGGER.info("[BuildingBridges] Sky Ward: no open-sky cell near {} {} in {}, dropping the tribute on the ground", job.x, job.z, dim);
                dropAll(level, ground, job.stacks);
                return true;
            }
        }
        level.setBlock(pos, block.defaultBlockState(), 3);
        List<ItemStack> rest = insert(level, pos, job.stacks);
        if (rest.size() == job.stacks.size() && !job.stacks.isEmpty() && handler(level, pos) == null) {
            // The chest has no item handler (unexpected block entity): keep the items, remove nothing.
            LOGGER.warn("[BuildingBridges] Sky Ward: chest at {} has no item handler capability, dropping the tribute", pos);
        }
        dropAll(level, pos.above(), rest);
        data.rememberChest(dim, pos);
        SkyWardBridge.registerTribute(level, pos, job.particle);
        return true;
    }

    /** The first open-sky cell standing on solid ground in the landing column, or a close column; null when none. */
    static BlockPos findChestPos(ServerLevel level, int x, int z) {
        return findChestPos(level, x, z, SEARCH_RADIUS);
    }

    /** As above with an explicit sideways radius (0 = only that column). */
    static BlockPos findChestPos(ServerLevel level, int x, int z, int radius) {
        List<int[]> cols = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                cols.add(new int[] {dx, dz});
            }
        }
        cols.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
        for (int[] c : cols) {
            int cx = x + c[0];
            int cz = z + c[1];
            if (!level.hasChunk(cx >> 4, cz >> 4)) {
                continue;
            }
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx, cz);
            for (int y = top; y > top - 3 && y > level.getMinBuildHeight() + 1; y--) {
                BlockPos p = new BlockPos(cx, y, cz);
                if (level.canSeeSky(p) && placeable(level, p)) {
                    return p;
                }
            }
        }
        return null;
    }

    /** Column type for the shore search: fluid surface, a column a chest can stand in, dry-but-unusable, or unloaded. */
    static MeteorWardColumns.Surface classify(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return MeteorWardColumns.Surface.UNLOADED;
        }
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        BlockState surface = level.getBlockState(new BlockPos(x, top - 1, z));
        if (!surface.getFluidState().isEmpty()) {
            return surface.getFluidState().is(FluidTags.LAVA) ? MeteorWardColumns.Surface.LAVA : MeteorWardColumns.Surface.WATER;
        }
        return findChestPos(level, x, z, 0) != null ? MeteorWardColumns.Surface.SOLID : MeteorWardColumns.Surface.OTHER;
    }

    private static boolean placeable(ServerLevel level, BlockPos p) {
        BlockState here = level.getBlockState(p);
        if (!(here.isAir() || here.canBeReplaced()) || !here.getFluidState().isEmpty()) {
            return false;
        }
        BlockPos below = p.below();
        BlockState b = level.getBlockState(below);
        return b.isFaceSturdy(level, below, Direction.UP) && b.getFluidState().isEmpty();
    }

    /** Inserts into the item handler of the block entity at pos; returns what did not fit. Never throws. */
    static List<ItemStack> insert(ServerLevel level, BlockPos pos, List<ItemStack> stacks) {
        List<ItemStack> rest = new ArrayList<>();
        IItemHandler h = handler(level, pos);
        for (ItemStack s : stacks) {
            if (s.isEmpty()) {
                continue;
            }
            if (h == null) {
                rest.add(s.copy());
                continue;
            }
            ItemStack left = ItemHandlerHelper.insertItemStacked(h, s.copy(), false);
            if (!left.isEmpty()) {
                rest.add(left);
            }
        }
        return rest;
    }

    private static IItemHandler handler(ServerLevel level, BlockPos pos) {
        try {
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) {
                return null;
            }
            for (Direction side : new Direction[] {null, Direction.UP, Direction.DOWN}) {
                IItemHandler h = be.getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
                if (h != null) {
                    return h;
                }
            }
        } catch (RuntimeException e) {
            LOGGER.debug("[BuildingBridges] Sky Ward: item handler lookup failed at {}", pos, e);
        }
        return null;
    }

    private static void dropAll(ServerLevel level, BlockPos at, List<ItemStack> stacks) {
        for (ItemStack s : stacks) {
            if (s.isEmpty()) {
                continue;
            }
            ItemEntity e = new ItemEntity(level, at.getX() + 0.5D, at.getY() + 0.2D, at.getZ() + 0.5D, s.copy());
            e.setDefaultPickUpDelay();
            level.addFreshEntity(e);
        }
    }
}
