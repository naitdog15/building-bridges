package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.WeakHashMap;

public final class CockroachSwarmPressure {
    public static final int SWARM_THRESHOLD = 50;
    public static final int EXILE_THRESHOLD = 100;
    public static final int CONTAINER_FULLNESS_PRESSURE_THRESHOLD = 13;
    private static final Map<ServerLevel, int[]> TRACKED_LIVE = new WeakHashMap<>();

    private CockroachSwarmPressure() {}

    public static void increment(ServerLevel level) {
        TRACKED_LIVE.computeIfAbsent(level, k -> new int[1])[0]++;
    }

    public static void decrement(ServerLevel level) {
        int[] counter = TRACKED_LIVE.get(level);
        if (counter != null && counter[0] > 0) {
            counter[0]--;
        }
    }

    public static boolean isExiled(ServerLevel level) {
        return countLoadedCockroaches(level) > EXILE_THRESHOLD;
    }

    public static boolean isSwarming(ServerLevel level) {
        int count = countLoadedCockroaches(level);
        return count > SWARM_THRESHOLD && count <= EXILE_THRESHOLD;
    }

    public static int countLoadedCockroaches(ServerLevel level) {
        int live = TRACKED_LIVE.getOrDefault(level, new int[1])[0];
        return live + CockroachContainerReserve.countTracked(level);
    }
}
