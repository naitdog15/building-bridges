package com.temog.notminelegacy.buildingbridges.compat.lso;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.toggle.LsoSereneSeasonsBreakerToggle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Failure hardening and same-tick memoisation for Legendary Survival Overhaul's Serene Seasons
 * temperature modifier. All state and logging for
 * {@link com.temog.notminelegacy.buildingbridges.mixin.compat.lso.LsoSereneSeasonsMixin} lives
 * here; the mixin itself is only the three injection anchors.
 *
 * <p>Deliberately imports NO LSO class, unlike {@link LsoIntegration} — this class is loaded
 * unconditionally (it carries a Forge event subscriber) and so cannot rely on a gate protecting
 * it, exactly like {@link LsoBridge}. The mixin that calls it is the gated side.
 *
 * <p><b>Breaker.</b> Upstream LSO reacts to any exception out of its Serene Seasons probe by
 * setting {@code LegendarySurvivalOverhaul.sereneSeasonsLoaded = false} — permanently and
 * silently killing seasonal temperature AND the calendar, season cards, tooltips and bonemeal
 * that read the same flag. Instead: suspend the seasonal contribution for 1200 ticks, retry, and
 * only give up for the session on the fourth failed probe — i.e. once three suspension windows
 * have genuinely elapsed, since failure N only means N-1 windows are behind us.
 *
 * <p><b>State is per-LEVEL, not per-side.</b> A broken seasonal query in one modded dimension
 * must not suspend Overworld seasonal temperature. Levels are weak keys so an unloaded level is
 * collectable; {@link #onLevelUnload} is the explicit belt-and-braces drop.
 *
 * <p><b>Memo.</b> {@code WeatherModifier.getWorldInfluence} calls this modifier a second time
 * during the same temperature calculation, and with tropical seasons enabled each call performs
 * five {@code level.getBiome()} lookups. Caching the successful result under
 * (level identity, packed position, game tick) collapses that duplicate work; it is
 * behaviour-neutral by construction, since the same level at the same position on the same tick
 * cannot produce a different answer. One slot per level is enough for the back-to-back double
 * call and keeps the memo from outliving the tick that wrote it. It is read at the probe call
 * site rather than at the head of {@code getWorldInfluence} so that LSO's own two guards
 * ({@code sereneSeasonsLoaded}, {@code Config.Baked.sereneSeasonsEnabled}) still run first — a
 * memo hit therefore replaces only work whose result it already knows.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SereneSeasonsBreaker {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int RETRY_SUSPEND_TICKS = 1200;
    private static final int MAX_FAILURE_WINDOWS = 3;

    private static final Map<Level, LevelState> STATE = Collections.synchronizedMap(new WeakHashMap<>());

    private SereneSeasonsBreaker() {}

    /**
     * Master switch. While off the mixin falls back to LSO's own behaviour; the per-level state is
     * dropped so re-enabling never honours a stale suspension or memo.
     */
    public static boolean isActive() {
        if (LsoSereneSeasonsBreakerToggle.on()) {
            return true;
        }
        synchronized (STATE) {
            if (!STATE.isEmpty()) {
                STATE.clear();
            }
        }
        return false;
    }

    private static final class LevelState {
        int consecutiveFailures;
        long suspendedUntilTick = Long.MIN_VALUE;
        boolean disabledForSession;

        long memoGameTime = Long.MIN_VALUE;
        long memoPos;
        float memoValue;
    }

    /** Whether this level's seasonal contribution is inside a retry window or off for the session. */
    public static boolean isSuppressed(Level level) {
        synchronized (STATE) {
            LevelState state = STATE.get(level);
            if (state == null) {
                return false;
            }
            return state.disabledForSession || level.getGameTime() < state.suspendedUntilTick;
        }
    }

    /**
     * The memoised result for this level/position/tick, or {@link Float#NaN} when there isn't
     * one. NaN is the "no answer" sentinel rather than a boxed {@code Float} because this runs
     * per player per temperature tick; a real result that somehow was NaN would simply never
     * register a hit.
     */
    public static float memoised(Level level, BlockPos pos) {
        long gameTime = level.getGameTime();
        long packedPos = pos.asLong();

        synchronized (STATE) {
            LevelState state = STATE.get(level);
            if (state != null && state.memoGameTime == gameTime && state.memoPos == packedPos) {
                return state.memoValue;
            }
            return Float.NaN;
        }
    }

    public static void recordSuccess(Level level, BlockPos pos, float value) {
        long gameTime = level.getGameTime();
        long packedPos = pos.asLong();

        synchronized (STATE) {
            LevelState state = STATE.computeIfAbsent(level, key -> new LevelState());
            state.consecutiveFailures = 0;
            state.memoGameTime = gameTime;
            state.memoPos = packedPos;
            state.memoValue = value;
        }
    }

    public static void recordFailure(Level level, Throwable failure) {
        long gameTime = level.getGameTime();
        int failures;
        boolean disabled;

        synchronized (STATE) {
            LevelState state = STATE.computeIfAbsent(level, key -> new LevelState());
            state.memoGameTime = Long.MIN_VALUE;
            failures = ++state.consecutiveFailures;
            disabled = failures > MAX_FAILURE_WINDOWS;
            if (disabled) {
                state.disabledForSession = true;
            } else {
                state.suspendedUntilTick = gameTime + RETRY_SUSPEND_TICKS;
            }
        }

        // Exactly one line per suspension window: the window's own fast path returns before the
        // probe can be reached again, so a second failure cannot be recorded until it expires.
        String dimension = level.dimension().location().toString();
        if (disabled) {
            LOGGER.error("[BuildingBridges] Serene Seasons seasonal temperature failed {} times in {} across {} retry windows — disabled in that dimension until the game is restarted. Other dimensions, and Legendary Survival Overhaul's other Serene Seasons features (calendar, season cards, tooltips, bonemeal), are unaffected.",
                    failures, dimension, MAX_FAILURE_WINDOWS, failure);
        } else {
            LOGGER.error("[BuildingBridges] Serene Seasons seasonal temperature failed in {} — suspended there for {} ticks, then retried (failure {} of {} before it is disabled for the session).",
                    dimension, RETRY_SUSPEND_TICKS, failures, MAX_FAILURE_WINDOWS + 1, failure);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) return;

        STATE.remove(level);
    }
}
