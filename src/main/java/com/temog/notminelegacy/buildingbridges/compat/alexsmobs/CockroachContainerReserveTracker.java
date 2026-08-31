package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class CockroachContainerReserveTracker {
    private static final Map<ResourceKey<Level>, Set<BlockPos>> ACTIVE_RESERVES = new HashMap<>();

    private CockroachContainerReserveTracker() {}

    static void register(ServerLevel level, BlockPos pos) {
        ACTIVE_RESERVES.computeIfAbsent(level.dimension(), key -> new HashSet<>()).add(pos.immutable());
    }

    static void unregister(ServerLevel level, BlockPos pos) {
        Set<BlockPos> positions = ACTIVE_RESERVES.get(level.dimension());
        if (positions != null) {
            positions.remove(pos);
        }
    }

    static Set<BlockPos> positions(ServerLevel level) {
        Set<BlockPos> positions = ACTIVE_RESERVES.get(level.dimension());
        return positions == null || positions.isEmpty() ? Set.of() : new HashSet<>(positions);
    }
}
