package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.server.level.ServerLevel;

import java.util.Map;
import java.util.WeakHashMap;

public final class CockroachSwarmPressure {
    public static final int SWARM_THRESHOLD = 50;
    public static final int EXILE_THRESHOLD = 100;
    public static final int CONTAINER_FULLNESS_PRESSURE_THRESHOLD = 13;
    private static final Map<ServerLevel, int[]> TRACKED_LIVE = new WeakHashMap<>();
    /** Per-level {gameTime, count} memo: every loaded cockroach asks for this count twice per tick
     *  (exiled + swarming), and countTracked() walks every tracked reserve container each call.
     *  One count per level per game tick is exact for all callers; live increments/decrements
     *  invalidate it so same-tick spawns/deaths are still observed. */
    private static final Map<ServerLevel, long[]> COUNT_CACHE = new WeakHashMap<>();

    private CockroachSwarmPressure() {}

    public static void increment(ServerLevel level) {
        TRACKED_LIVE.computeIfAbsent(level, k -> new int[1])[0]++;
        invalidateCount(level);
    }

    public static void decrement(ServerLevel level) {
        int[] counter = TRACKED_LIVE.get(level);
        if (counter != null && counter[0] > 0) {
            counter[0]--;
        }
        invalidateCount(level);
    }

    private static void invalidateCount(ServerLevel level) {
        long[] cache = COUNT_CACHE.get(level);
        if (cache != null) {
            cache[0] = Long.MIN_VALUE;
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
        long gameTime = level.getGameTime();
        long[] cache = COUNT_CACHE.get(level);
        if (cache != null && cache[0] == gameTime) {
            return (int) cache[1];
        }
        int[] liveCounter = TRACKED_LIVE.get(level);
        int live = liveCounter == null ? 0 : liveCounter[0];
        int count = live + CockroachContainerReserve.countTracked(level);
        if (cache == null) {
            cache = new long[2];
            COUNT_CACHE.put(level, cache);
        }
        cache[0] = gameTime;
        cache[1] = count;
        return count;
    }
}
