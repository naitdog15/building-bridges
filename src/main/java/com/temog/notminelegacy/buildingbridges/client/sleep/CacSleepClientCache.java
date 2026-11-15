package com.temog.notminelegacy.buildingbridges.client.sleep;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-only store of "entity id -> sleep state", fed by {@code CacSleepStatePacket}. Referenced
 * only from the packet's client lambda, client mixins and client event handlers (never from
 * server code). Entities are looked up by id and never retained.
 *
 * <p>Bounding: {@link #applyFromPacket} ignores ids that do not exist in the current client level;
 * {@code CacSleepClientEvents} evicts an id on {@code EntityLeaveLevelEvent} and clears the map on
 * login, logout and client level unload.
 */
public final class CacSleepClientCache {

    private static final class State {
        boolean asleep;
        long sleepStart;
        long wakeTick;
    }

    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    private CacSleepClientCache() {}

    /** Packet entry point (client thread): drops updates for entities that are not in the client level. */
    public static void applyFromPacket(int entityId, boolean asleep) {
        try {
            Level level = Minecraft.getInstance().level;
            if (level == null || level.getEntity(entityId) == null) return;
            set(entityId, asleep, level.getGameTime());
        } catch (Throwable t) {
            // cosmetic
        }
    }

    public static void set(int entityId, boolean asleep, long gameTime) {
        if (asleep) {
            State s = STATES.computeIfAbsent(entityId, k -> new State());
            synchronized (s) {
                if (!s.asleep) {
                    s.asleep = true;
                    s.sleepStart = gameTime;
                }
                s.wakeTick = 0L;
            }
        } else {
            State s = STATES.get(entityId);
            if (s == null) return;
            synchronized (s) {
                if (s.asleep) {
                    s.asleep = false;
                    s.sleepStart = 0L;
                    s.wakeTick = gameTime;
                }
            }
        }
    }

    public static boolean isAsleep(Entity e) {
        if (e == null) return false;
        State s = STATES.get(e.getId());
        return s != null && s.asleep;
    }

    /** Client game time when it fell asleep, or 0 when not asleep. */
    public static long sleepStartTick(Entity e) {
        if (e == null) return 0L;
        State s = STATES.get(e.getId());
        return s != null && s.asleep ? s.sleepStart : 0L;
    }

    /** Client game time when it last woke (kept until the entity is gone, for the exit clip), or 0. */
    public static long wakeTick(Entity e) {
        if (e == null) return 0L;
        State s = STATES.get(e.getId());
        return s != null && !s.asleep ? s.wakeTick : 0L;
    }

    public static void remove(int entityId) {
        STATES.remove(entityId);
    }

    public static void clear() {
        STATES.clear();
    }
}
