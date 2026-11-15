package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-level, per-game-tick budget for the expensive shelter searches of {@link EcosystemSleepGoal}.
 * At most {@code budget} searches are granted per level per game tick; the counter resets as soon as the
 * game time changes. The map is keyed by the dimension {@link ResourceKey} only (a tiny interned value,
 * never the level or any entity), so nothing can leak and a reload simply starts a fresh counter.
 */
public final class SleepScanBudget {

    /** dimension key -> {lastGameTime, used}. */
    private static final Map<ResourceKey<Level>, long[]> STATE = new HashMap<>();

    /** Sanity cap: a world never has this many dimensions; guards against pathological growth. */
    private static final int MAX_KEYS = 64;

    private SleepScanBudget() {}

    /** Try to take one search from the configured per-tick budget. */
    public static boolean tryAcquire(Level level) {
        return tryAcquire(level, CrittersBridgeConfig.sleepMaxShelterSearchesPerTick());
    }

    /** Try to take one search from an explicit per-tick budget (values below 1 are treated as 1). */
    public static boolean tryAcquire(Level level, int budget) {
        long now = level.getGameTime();
        int cap = Math.max(1, budget);
        synchronized (STATE) {
            if (STATE.size() > MAX_KEYS) {
                STATE.clear();
            }
            long[] s = STATE.computeIfAbsent(level.dimension(), k -> new long[] {Long.MIN_VALUE, 0L});
            if (s[0] != now) {
                s[0] = now;
                s[1] = 0L;
            }
            if (s[1] >= cap) {
                return false;
            }
            s[1]++;
            return true;
        }
    }
}
