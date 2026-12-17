package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Per-dimension registries of the places the weave works on, so nothing searches block entities: running reactor
 * controllers and burning furnaces. A controller registers itself on its first server tick; an entry is dropped when
 * its block entity is removed or replaced (checked whenever the registry is walked), when its chunk or level
 * unloads, and when the server stops. Server thread only.
 */
public final class ActiveRegistries {
    private static final Map<ResourceKey<Level>, Map<Long, BlockEntity>> CONTROLLERS = new HashMap<>();
    private static final Map<ResourceKey<Level>, Set<Long>> FURNACES = new HashMap<>();

    private ActiveRegistries() {}

    public static void registerController(BlockEntity controller) {
        Level level = controller.getLevel();
        if (level != null && !level.isClientSide) {
            CONTROLLERS.computeIfAbsent(level.dimension(), k -> new HashMap<>())
                    .put(controller.getBlockPos().asLong(), controller);
        }
    }

    /** Runs the action for every live controller of the level. Removed or replaced block entities are dropped on the way. */
    public static void forEachController(Level level, Consumer<BlockEntity> action) {
        Map<Long, BlockEntity> map = CONTROLLERS.get(level.dimension());
        if (map == null) {
            return;
        }
        List<BlockEntity> live = new ArrayList<>(map.size());
        map.values().removeIf(be -> {
            boolean gone = be.isRemoved() || be.getLevel() != level || level.getBlockEntity(be.getBlockPos()) != be;
            if (!gone) {
                live.add(be);
            }
            return gone;
        });
        live.forEach(action);
    }

    public static int controllerCount(Level level) {
        Map<Long, BlockEntity> map = CONTROLLERS.get(level.dimension());
        return map == null ? 0 : map.size();
    }

    public static void registerFurnace(Level level, BlockPos pos) {
        if (!level.isClientSide) {
            FURNACES.computeIfAbsent(level.dimension(), k -> new HashSet<>()).add(pos.asLong());
        }
    }

    public static void unregisterFurnace(Level level, BlockPos pos) {
        Set<Long> set = FURNACES.get(level.dimension());
        if (set != null) {
            set.remove(pos.asLong());
        }
    }

    /** A snapshot of the registered furnace positions of the level (the caller validates what it finds there). */
    public static List<BlockPos> furnaces(Level level) {
        Set<Long> set = FURNACES.get(level.dimension());
        List<BlockPos> out = new ArrayList<>();
        if (set != null) {
            for (long key : set) {
                out.add(BlockPos.of(key));
            }
        }
        return out;
    }

    public static int furnaceCount(Level level) {
        Set<Long> set = FURNACES.get(level.dimension());
        return set == null ? 0 : set.size();
    }

    public static void invalidateChunk(Level level, ChunkPos chunk) {
        Map<Long, BlockEntity> map = CONTROLLERS.get(level.dimension());
        if (map != null) {
            map.keySet().removeIf(key -> inChunk(key, chunk));
        }
        Set<Long> set = FURNACES.get(level.dimension());
        if (set != null) {
            set.removeIf(key -> inChunk(key, chunk));
        }
    }

    private static boolean inChunk(long key, ChunkPos chunk) {
        BlockPos p = BlockPos.of(key);
        return SectionPos.blockToSectionCoord(p.getX()) == chunk.x && SectionPos.blockToSectionCoord(p.getZ()) == chunk.z;
    }

    public static void clearLevel(Level level) {
        CONTROLLERS.remove(level.dimension());
        FURNACES.remove(level.dimension());
    }

    public static void clearAll() {
        CONTROLLERS.clear();
        FURNACES.clear();
    }
}
