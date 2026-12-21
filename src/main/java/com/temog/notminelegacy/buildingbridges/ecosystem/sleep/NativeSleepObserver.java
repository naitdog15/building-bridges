package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Passive server-side observer of the Alex's Mobs / Naturalist mobs that sleep on their own
 * ({@link NativeSleepCatalog}). It never changes WHEN they sleep (their own goal / timers own that); it
 * only watches vanilla {@link LivingEntity#isSleeping()} (SRG {@code m_5803_}, overridden by every listed
 * class to read its own SLEEPING entity data) and drives {@link SleepSoundPlayer}: settle when the mob
 * falls asleep, breath / rare while it sleeps, wake when it wakes. The ambient mute while asleep is
 * {@link #shouldMuteAmbient} (read by {@code NativeSleepAmbientMuteMixin} on {@code Mob.playAmbientSound}).
 * {@code EcosystemSleepGoal} is never attached to these mobs (two schedulers would fight). The catalog's GOAL
 * rows (Naturalist deer, lizard) are never watched here; {@link #shouldMuteAmbient} also mutes them while BB's
 * sleep goal has them asleep ({@link CacSleepSync#isAsleep}).
 *
 * <p>Mod-import-free: only registry ids. {@link #enable(String)} is called per mod namespace from the
 * mod's own {@code ModList.isLoaded} gate in {@code BuildingBridges}, so with one mod missing its ids are
 * simply never watched (and no class of either mod is ever referenced). The Forge listener is registered
 * once, however many namespaces are enabled.
 *
 * <p>Cost for every other entity: one {@code getType()} plus one identity-hash-set lookup per tick.
 *
 * <p>Debounce: a sleep/wake change must hold for {@value #DEBOUNCE_TICKS} ticks before it counts (a flicker
 * of the native flag makes no sound), and a nap shorter than {@value #MIN_NAP_FOR_WAKE_TICKS} ticks ends
 * without a wake sound. A mob first seen already asleep (chunk load, saved "Sleeping" NBT) starts silently,
 * and death / unload / removal stops silently. Babies use the shared baby pitch/volume rule in
 * {@link SleepSoundPlayer}. {@link EcosystemTameGuard#mustNotAct} is honoured for parity with the CAC path
 * (it only covers tamed CAC pets and capybaras, so it never blocks one of these mobs today).
 */
public final class NativeSleepObserver {
    private NativeSleepObserver() {}

    static final int DEBOUNCE_TICKS = 10;
    static final int MIN_NAP_FOR_WAKE_TICKS = 40;

    private static final Set<String> ENABLED_NAMESPACES = Collections.synchronizedSet(new LinkedHashSet<>());
    private static boolean listenerRegistered;
    /** Resolved lazily on the first tick after registries are frozen; null = not resolved yet. */
    @Nullable
    private static volatile Set<EntityType<?>> watchedTypes;
    /** GOAL rows of the catalog (BB sleep goal owns their sleep), resolved like {@link #watchedTypes}. */
    @Nullable
    private static volatile Set<EntityType<?>> goalTypes;

    /** Server thread only (the handler returns before touching it on the client). */
    private static final Map<Mob, Tracker> TRACKERS = new WeakHashMap<>();

    private static final class Tracker {
        boolean confirmedAsleep;
        boolean rawAsleep;
        long rawChangedAt;
        long sleepStartedAt;
        /** Game time of the last tick the raw flag read asleep (facing-lock grace); MIN_VALUE = never. */
        long facingAsleepAt = Long.MIN_VALUE;
        @Nullable SleepSoundPlayer.State sound;
    }

    /**
     * Facing-lock grace: the lock survives this many ticks of a false raw {@code isSleeping()} (a one-tick blink of the
     * native flag, seen on the AM tiger in the 2026-11-07 facing play-test) so the blink neither drops the lock nor
     * re-captures it at a turned yaw on the next asleep tick. Skipped at once when the mob was hurt or has a target
     * (a real wake), so a waking, fleeing or attacking mob is held for at most this many ticks otherwise.
     */
    static final int FACING_RELEASE_GRACE_TICKS = 2;

    /** Watch the catalog rows of {@code namespace} ("alexsmobs" / "naturalist"). Call at mod construction. */
    public static synchronized void enable(String namespace) {
        ENABLED_NAMESPACES.add(namespace);
        watchedTypes = null; // re-resolve with the new namespace
        goalTypes = null;
        if (!listenerRegistered) {
            listenerRegistered = true;
            MinecraftForge.EVENT_BUS.addListener(NativeSleepObserver::onLivingTick);
            MinecraftForge.EVENT_BUS.addListener(NativeSleepObserver::onLeaveLevel);
        }
    }

    /** True if {@code type} is a watched native sleeper (any side). */
    public static boolean isWatched(EntityType<?> type) {
        Set<EntityType<?>> types = watchedTypes();
        return !types.isEmpty() && types.contains(type);
    }

    /**
     * Mute the mob's own ambient sound now? Watched type, natively asleep, config on. Independent of the
     * sleep-sound switches (a user may want silence without the BB sounds).
     */
    public static boolean shouldMuteAmbient(Mob mob) {
        if (mob == null) {
            return false;
        }
        if (isWatched(mob.getType())) {
            return mob.isSleeping() && AmNatSleepConfig.muteNativeAmbientWhileAsleep();
        }
        // GOAL rows (Naturalist deer, lizard): asleep = BB's sleep goal has them resting. CacSleepSync.isAsleep is
        // server-side only, which is where Mob.playAmbientSound actually emits the sound.
        Set<EntityType<?>> goal = goalTypes();
        if (!goal.isEmpty() && goal.contains(mob.getType())) {
            return CacSleepSync.isAsleep(mob) && AmNatSleepConfig.muteNativeAmbientWhileAsleep();
        }
        return false;
    }

    private static Set<EntityType<?>> watchedTypes() {
        Set<EntityType<?>> types = watchedTypes;
        if (types != null) {
            return types;
        }
        Set<EntityType<?>> resolved = resolveTypes(false);
        if (resolved != null) {
            watchedTypes = resolved;
            return resolved;
        }
        return Set.of(); // registry not ready: try again next call
    }

    private static Set<EntityType<?>> goalTypes() {
        Set<EntityType<?>> types = goalTypes;
        if (types != null) {
            return types;
        }
        Set<EntityType<?>> resolved = resolveTypes(true);
        if (resolved != null) {
            goalTypes = resolved;
            return resolved;
        }
        return Set.of();
    }

    /** Catalog rows of the enabled namespaces with the given driver, or null when the registry is not ready. */
    @Nullable
    private static Set<EntityType<?>> resolveTypes(boolean goalRows) {
        Set<EntityType<?>> out = new HashSet<>();
        try {
            for (NativeSleepCatalog.Entry e : NativeSleepCatalog.entries()) {
                if (e.goalDriven() != goalRows) {
                    continue; // the observer watches NATIVE rows only; GOAL rows are the sleep goal's
                }
                ResourceLocation id = ResourceLocation.tryParse(e.entityId());
                if (id == null || !ENABLED_NAMESPACES.contains(id.getNamespace())) {
                    continue;
                }
                // containsKey first: the entity-type registry is defaulted (pig), getValue never returns null
                if (ForgeRegistries.ENTITY_TYPES.containsKey(id)) {
                    EntityType<?> t = ForgeRegistries.ENTITY_TYPES.getValue(id);
                    if (t != null) {
                        out.add(t);
                    }
                }
            }
        } catch (Throwable t) {
            return null;
        }
        return Collections.unmodifiableSet(out);
    }

    private static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity living = event.getEntity();
        if (!(living instanceof Mob mob) || !isWatched(mob.getType()) || mob.level().isClientSide()) {
            return;
        }
        if (!AmNatSleepConfig.bridgeEnabled()) {
            releaseAllWhileOff(); // master off: no sounds, no facing lock, nothing tracked (a no-op once drained)
            return;
        }
        try {
            tickMob(mob);
        } catch (Throwable ignored) {
            // never break an entity tick over a sound
        }
        try {
            tickFacing(mob);
        } catch (Throwable ignored) {
            // never break an entity tick over the facing lock
        }
    }

    /**
     * Live native flag plus the release grace: SleepFacingLock drops the entry at level END once the mob's own code has
     * kept it awake for more than {@link #FACING_RELEASE_GRACE_TICKS} ticks, or at once on a hurt / target wake.
     */
    private static final java.util.function.Predicate<Mob> NATIVE_ASLEEP = NativeSleepObserver::facingHeld;

    private static boolean facingHeld(Mob m) {
        if (!m.isAlive()) {
            return false;
        }
        if (m.isSleeping()) {
            return true;
        }
        if (m.hurtTime > 0 || m.getTarget() != null) {
            return false; // a real wake: no grace
        }
        Tracker tr = TRACKERS.get(m);
        return tr != null && tr.facingAsleepAt != Long.MIN_VALUE
                && m.level().getGameTime() - tr.facingAsleepAt <= FACING_RELEASE_GRACE_TICKS;
    }

    /**
     * Facing lock ({@link SleepFacingLock}, config {@code holdFacingWhileAsleep}) for the native sleepers. Follows the
     * RAW {@code isSleeping()} flag, not the debounced one: the lock starts on the first asleep tick (no 10-tick drift
     * at nap start) and is freed after at most {@link #FACING_RELEASE_GRACE_TICKS} awake ticks (immediately on a hurt
     * or target wake), not after the 10-tick sound debounce. Inside the grace the entry is neither refreshed nor
     * re-captured, so the yaw stays the one captured at nap start. The gate itself lives in SleepFacingLock.
     */
    private static void tickFacing(Mob mob) {
        if (mob.isAlive() && mob.isSleeping()) {
            Tracker tr = TRACKERS.get(mob);
            if (tr != null) {
                tr.facingAsleepAt = mob.level().getGameTime();
            }
            SleepFacingLock.hold(mob, NATIVE_ASLEEP);
        } else if (!facingHeld(mob)) {
            SleepFacingLock.release(mob);
        }
        // else: inside the blink grace, keep the entry untouched
    }

    private static void tickMob(Mob mob) {
        long now = mob.level().getGameTime();
        Tracker tr = TRACKERS.get(mob);
        boolean raw = mob.isAlive() && mob.isSleeping();
        if (tr == null) {
            tr = new Tracker();
            tr.rawAsleep = raw;
            tr.rawChangedAt = now;
            tr.confirmedAsleep = raw;
            if (raw) {
                // first seen already asleep: no settle
                tr.sleepStartedAt = now;
                tr.sound = soundsAllowed(mob) ? SleepSoundPlayer.startNative(mob, false) : null;
            }
            TRACKERS.put(mob, tr);
            return;
        }
        if (!mob.isAlive()) {
            if (tr.confirmedAsleep) {
                SleepSoundPlayer.stopNative(mob, tr.sound, false);
            }
            TRACKERS.remove(mob);
            return;
        }
        if (raw != tr.rawAsleep) {
            tr.rawAsleep = raw;
            tr.rawChangedAt = now;
        }
        if (raw != tr.confirmedAsleep && now - tr.rawChangedAt >= DEBOUNCE_TICKS) {
            tr.confirmedAsleep = raw;
            if (raw) {
                tr.sleepStartedAt = now;
                tr.sound = soundsAllowed(mob) ? SleepSoundPlayer.startNative(mob, true) : null;
            } else {
                // the debounce delay is part of the nap: measure from the confirmed start to the raw change
                boolean longNap = tr.rawChangedAt - tr.sleepStartedAt >= MIN_NAP_FOR_WAKE_TICKS;
                SleepSoundPlayer.stopNative(mob, tr.sound, longNap && soundsAllowed(mob));
                tr.sound = null;
            }
            return;
        }
        if (tr.confirmedAsleep) {
            if (tr.sound == null) {
                if (soundsAllowed(mob)) {
                    // sounds became allowed mid-nap (config edit, unsilenced): pick up without a settle
                    tr.sound = SleepSoundPlayer.startNative(mob, false);
                }
            } else if (soundsAllowed(mob)) {
                SleepSoundPlayer.tickNative(mob, tr.sound);
            }
        }
    }

    /** Silent or tame-guarded mobs make no sleep sounds (the per-mob / master switches live in the player). */
    private static boolean soundsAllowed(Mob mob) {
        return !mob.isSilent() && !EcosystemTameGuard.mustNotAct(mob);
    }

    /**
     * Bridge master switched off: silently end every running native sleep sound, free every facing lock and forget the
     * trackers, once. A mob still asleep when the master comes back is picked up as "first seen already asleep" (no
     * settle sound). Server thread only, like {@link #TRACKERS}.
     */
    private static void releaseAllWhileOff() {
        if (TRACKERS.isEmpty()) {
            return;
        }
        try {
            for (Map.Entry<Mob, Tracker> e : TRACKERS.entrySet()) {
                Mob m = e.getKey();
                Tracker tr = e.getValue();
                if (m == null || tr == null) {
                    continue;
                }
                if (tr.confirmedAsleep) {
                    SleepSoundPlayer.stopNative(m, tr.sound, false);
                }
                SleepFacingLock.release(m);
            }
        } catch (Throwable ignored) {
            // never break an entity tick over a switch-off cleanup
        } finally {
            TRACKERS.clear();
        }
    }

    private static void onLeaveLevel(EntityLeaveLevelEvent event) {
        Entity e = event.getEntity();
        if (!(e instanceof Mob mob) || e.level().isClientSide() || !isWatched(mob.getType())) {
            return;
        }
        SleepFacingLock.release(mob);
        Tracker tr = TRACKERS.remove(mob);
        if (tr != null && tr.confirmedAsleep) {
            SleepSoundPlayer.stopNative(mob, tr.sound, false); // unload / removal: silent
        }
    }
}
