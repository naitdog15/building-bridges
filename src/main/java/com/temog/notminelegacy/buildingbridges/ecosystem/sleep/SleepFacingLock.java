package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Generic, mod-import-free yaw lock for sleeping mobs (server side). A sleeping mob keeps the facing it had when it
 * fell asleep for the whole nap, instead of turning its body toward whatever its head looks at.
 *
 * <p>Why a lock is needed: vanilla {@code Mob.tickHeadTurn} (both sides) runs {@code BodyRotationControl.clientTick},
 * which drags {@code yBodyRot} onto {@code yHeadRot} (any head jump over 15 degrees, then a full alignment after ten
 * ticks of a stable head) and sets {@code yBodyRot = yRot} whenever the mob's position changes. Any head writer
 * (LookControl targets from look goals that are not blocked, mod-internal look code) therefore turns the body.
 *
 * <p>Order: the lock is re-asserted at {@link TickEvent.LevelTickEvent} END, after every entity of the level has
 * ticked (goals, move/look controls, {@code tickHeadTurn}), and before the next tick's {@code chunkSource.tick}
 * runs {@code ServerEntity.sendChanges}. So the tracked values sent to clients are always the locked ones. The
 * client rebuilds its body rotation from the synced {@code yRot} and {@code yHeadRot} (there is no body packet), so
 * with all three pinned to the same value it converges onto the lock and stays there.
 *
 * <p>Contract:
 * <ul>
 *   <li>{@link #hold(Mob, Predicate)} captures the facing ({@code yBodyRot}, what the body model shows) on the FIRST
 *       call only; later calls only refresh the entry. Callers call it every tick while the mob is asleep.</li>
 *   <li>{@link #release(Mob)} removes the entry at once. Callers release on every exit path; a release inside the
 *       mob's tick means the same tick's END pass no longer touches it (wake turn-to-flee is never held).</li>
 *   <li>Safety net, checked by the END pass for every entry: removed / dead / other level, a {@code stillAsleep}
 *       predicate that is false now, passenger / vehicle / leashed, or not refreshed for {@value #STALE_TICKS} ticks:
 *       the entry is dropped without a re-assert.</li>
 *   <li>Only yaw is locked ({@code yRot, yRotO, yBodyRot, yBodyRotO, yHeadRot, yHeadRotO}); pitch and position are
 *       never touched (the cachalot float mixin owns its xRot).</li>
 * </ul>
 *
 * <p>Client resync: the vanilla tracker only sends a head packet when the server head CHANGES, which a locked mob's
 * never does, so a client-side body control that turned the new client entity (Naturalist SmartBodyHelper, see
 * {@code NaturalistSmartBodyHelperPrimeMixin}) would never be corrected. The END pass therefore resends the locked
 * head yaw (and the entity yaw while still) to the mob's trackers every {@value #SYNC_INTERVAL_TICKS} ticks and
 * {@value #TRACK_SYNC_DELAY_TICKS} ticks after a player starts tracking it. No trackers = no packets.
 *
 * <p>Server thread only: {@link #hold} ignores client-level mobs, the END pass ignores client levels.
 */
public final class SleepFacingLock {
    private SleepFacingLock() {}

    /** An entry not refreshed by {@link #hold} for this many ticks is dropped (owner stopped ticking or forgot). */
    static final int STALE_TICKS = 40;

    /** Periodic resend of the locked facing to the mob's trackers (2 tiny packets per locked mob per second). */
    static final int SYNC_INTERVAL_TICKS = 20;
    /**
     * Resend this many ticks after a player starts tracking a locked mob: after the new client entity's first ticks,
     * in which a client-side body control (Naturalist SmartBodyHelper's zero-filled history) may have turned it.
     */
    static final int TRACK_SYNC_DELAY_TICKS = 12;

    private static final class Entry {
        final float yaw;
        final Predicate<Mob> stillAsleep;
        long lastRefresh;
        long nextSync;

        Entry(float yaw, Predicate<Mob> stillAsleep, long lastRefresh) {
            this.yaw = yaw;
            this.stillAsleep = stillAsleep;
            this.lastRefresh = lastRefresh;
            this.nextSync = lastRefresh + SYNC_INTERVAL_TICKS;
        }
    }

    /** Weak keys: an unloaded mob that nobody released can never be kept alive by this map. Server thread only. */
    private static final Map<Mob, Entry> LOCKS = new WeakHashMap<>();

    private static volatile boolean registered;
    private static volatile BooleanSupplier enabled = () -> true;

    /**
     * Registers the Forge listeners once. {@code enabledGate} is read every tick (a runtime config edit takes effect
     * at once); false clears every lock.
     */
    public static synchronized void register(BooleanSupplier enabledGate) {
        if (enabledGate != null) {
            enabled = enabledGate;
        }
        if (registered) {
            return;
        }
        registered = true;
        MinecraftForge.EVENT_BUS.addListener(SleepFacingLock::onLevelTick);
        MinecraftForge.EVENT_BUS.addListener(SleepFacingLock::onServerStopping);
        MinecraftForge.EVENT_BUS.addListener(SleepFacingLock::onStartTracking);
    }

    /** A player starts tracking a locked mob: resend the facing once its new client entity has settled. */
    private static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        Entry e = LOCKS.get(mob);
        if (e != null) {
            e.nextSync = Math.min(e.nextSync, level.getGameTime() + TRACK_SYNC_DELAY_TICKS);
        }
    }

    /**
     * Sends the locked facing to everyone tracking the mob (none tracking = nothing sent): the head yaw (the client
     * body controls pull the body onto it) and, while the mob is not moving, the entity yaw. There is no packet for
     * {@code yBodyRot}; the client derives it from these two.
     */
    private static void broadcastFacing(ServerLevel level, Mob mob, float yaw) {
        byte y = (byte) Mth.floor(yaw * 256.0F / 360.0F);
        level.getChunkSource().broadcast(mob, new ClientboundRotateHeadPacket(mob, y));
        // A Rot packet lerps the client to its CURRENT position: skip it for a mob moving this tick (a sleeping
        // cachalot surfacing for air) so its position lerp is not cut short; the vanilla tracker sends yRot then.
        if (mob.getX() == mob.xo && mob.getY() == mob.yo && mob.getZ() == mob.zo) {
            byte x = (byte) Mth.floor(mob.getXRot() * 256.0F / 360.0F);
            level.getChunkSource().broadcast(mob, new ClientboundMoveEntityPacket.Rot(mob.getId(), y, x, mob.onGround()));
        }
    }

    /**
     * Hold this mob's facing while {@code stillAsleep} stays true. First call captures {@code yBodyRot}; later calls
     * only refresh. No-op on a client, when not registered or switched off, and for riding / ridden / leashed mobs
     * (an existing entry is then dropped).
     */
    public static void hold(Mob mob, Predicate<Mob> stillAsleep) {
        if (mob == null || stillAsleep == null || !registered || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        if (!gateOn() || blocked(mob)) {
            LOCKS.remove(mob);
            return;
        }
        long now = level.getGameTime();
        Entry e = LOCKS.get(mob);
        if (e == null) {
            LOCKS.put(mob, new Entry(mob.yBodyRot, stillAsleep, now));
        } else {
            e.lastRefresh = now;
        }
    }

    /** Stop holding this mob's facing now. Safe to call any number of times, on any side. */
    public static void release(Mob mob) {
        if (mob == null || mob.level().isClientSide()) {
            return;
        }
        LOCKS.remove(mob);
    }

    private static boolean blocked(Mob mob) {
        return mob.isPassenger() || mob.isVehicle() || mob.isLeashed();
    }

    private static boolean gateOn() {
        try {
            return enabled.getAsBoolean();
        } catch (Throwable t) {
            return true;
        }
    }

    private static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !event.side.isServer() || !(event.level instanceof ServerLevel level)) {
            return;
        }
        if (LOCKS.isEmpty()) {
            return;
        }
        if (!gateOn()) {
            LOCKS.clear();
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<Mob, Entry>> it = LOCKS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Mob, Entry> me = it.next();
            Mob mob = me.getKey();
            if (mob == null || mob.isRemoved() || !mob.isAlive()) {
                it.remove();
                continue;
            }
            if (mob.level() != level) {
                continue; // another dimension's pass handles it
            }
            Entry e = me.getValue();
            boolean asleep;
            try {
                asleep = e.stillAsleep.test(mob);
            } catch (Throwable t) {
                asleep = false;
            }
            if (!asleep || blocked(mob) || now - e.lastRefresh > STALE_TICKS) {
                it.remove();
                continue;
            }
            float yaw = e.yaw;
            mob.setYRot(yaw);
            mob.yRotO = yaw;
            mob.yBodyRot = yaw;
            mob.yBodyRotO = yaw;
            mob.yHeadRot = yaw;
            mob.yHeadRotO = yaw;
            if (now >= e.nextSync) {
                e.nextSync = now + SYNC_INTERVAL_TICKS;
                try {
                    broadcastFacing(level, mob, yaw);
                } catch (Throwable ignored) {
                    // cosmetic resend; never break the level tick
                }
            }
        }
    }

    /** Integrated-server stop shares a JVM with the client: do not carry entries into the next world. */
    private static void onServerStopping(ServerStoppingEvent event) {
        LOCKS.clear();
    }
}
