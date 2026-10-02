package com.temog.notminelegacy.buildingbridges.client.sound;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Owns the Naturalist dragonfly loop instances ({@link DragonflyLoopSoundInstance}) for Critters and
 * Companions dragonflies. CLIENT-ONLY, driven by {@link CritterAudioBridge}; active when
 * {@code dragonflyHumMode} is REPLACE (default) or LAYER (very soft, pitch-matched to CAC's loop length: see
 * {@link DragonflyLoopSoundInstance}).
 * CAC loops its own {@code entity.dragonfly.ambient} on every dragonfly from its {@code ClientPacketListenerMixin}
 * the moment the entity is added on the client; this loop is started as close to that moment as practical.
 *
 * <p><b>LAYER design:</b> instead of hooking join/tracking callbacks (which can fire twice), the manager rescans every
 * {@value #SCAN_INTERVAL} ticks (so a new dragonfly gets its layer at most 0.1 s after CAC's own loop starts; exact
 * phase alignment cannot be guaranteed), picks the nearest {@code dragonflyLoopMaxInstances} (default 3, max 16) alive,
 * non-silent dragonflies within {@value #RANGE} blocks (flying or landed: a landed one keeps playing like CAC's constant,
 * never-stopping hum, so the loop phase stays locked; only sitting silences it), and keeps exactly one instance per entity UUID
 * (map keyed by UUID = dedupe). Dragonflies that drop out of the set (further away, silent, dead, unloaded)
 * have their instance released: it fades out and stops itself. Instances that stopped are removed from the map.
 *
 * <p><b>REPLACE design:</b> the manager owns an "admitted" set of dragonfly UUIDs. {@code CritterDragonflyHumMixin} asks
 * {@link #admit} the first time the engine tries to start CAC's instance for an entity; admission succeeds only while fewer
 * than {@code dragonflyReplaceMaxInstances} (default 8) entities are admitted (first come, first served; dead/unloaded ones
 * are pruned every scan after a short grace), and an admitted entity's CAC hum stays suppressed. Only admitted dragonflies
 * get a Naturalist instance (volume 0.8, pitch 1.0, within {@value #RANGE} blocks, silent ones skipped); every other
 * dragonfly keeps CAC's hum, so beyond the cap nothing goes silent. When replacement stops being active
 * ({@link #revive}) CAC's own never-started instances (kept in the admitted map) are re-queued for the still-alive entities
 * and the set is cleared. Everything runs on the client main thread.
 * {@link #releaseAll()} runs on logout and when there is no level.
 *
 * <p><b>Failure handling:</b> exceptions propagate to {@link CritterAudioBridge}, which counts them and disables the
 * bridge after repeated failures (then calls {@link #revive}); nothing here throws into vanilla's tick or render path.
 *
 * <p><b>Non-goals:</b> LAYER does not touch CAC's loop; no ambient one-shots; no entity sound overrides.
 */
final class DragonflyLoopManager {

    private static final int SCAN_INTERVAL = 2;
    private static final double RANGE = 32.0;
    /** Scan units an admitted entity may be missing from the level before it is pruned. */
    private static final int ADMIT_GRACE = 40;

    private static final class Admitted {
        final Object cacInstance;
        final int sinceScan;

        Admitted(Object cacInstance, int sinceScan) {
            this.cacInstance = cacInstance;
            this.sinceScan = sinceScan;
        }
    }

    private static final Map<UUID, DragonflyLoopSoundInstance> ACTIVE = new HashMap<>();
    private static final Map<UUID, Admitted> ADMITTED = new HashMap<>();
    private static int countdown;
    private static int scans;
    private static ClientLevel lastLevel;
    private static boolean lastReplace;

    private DragonflyLoopManager() {}

    /** Releases every Naturalist instance (they fade out and stop) but keeps the admitted set. */
    static void releaseInstances() {
        for (DragonflyLoopSoundInstance i : ACTIVE.values()) i.release();
        ACTIVE.clear();
        countdown = 0;
    }

    /** Logout / no level / full reset: instances and admitted set. Nothing is re-queued (the level is gone). */
    static void releaseAll() {
        releaseInstances();
        ADMITTED.clear();
        lastLevel = null;
    }

    /** First-come admission under {@code dragonflyReplaceMaxInstances}; true = CAC's hum for this entity is suppressed. */
    static boolean admit(UUID id, Object cacInstance) {
        if (ADMITTED.containsKey(id)) return true;
        if (ADMITTED.size() >= CritterAudioBridge.replaceMax()) return false;
        ADMITTED.put(id, new Admitted(cacInstance, scans));
        return true;
    }

    static boolean isAdmitted(UUID id) {
        return ADMITTED.containsKey(id);
    }

    /** Replacement is over: give every still-alive admitted dragonfly its own CAC hum back and drop our instances. */
    static void revive(Minecraft mc) {
        if (ADMITTED.isEmpty() && ACTIVE.isEmpty()) return;
        Map<UUID, Admitted> copy = new HashMap<>(ADMITTED);
        ADMITTED.clear(); // un-suppress first: canPlaySound of CAC's instances now passes through
        releaseInstances();
        ClientLevel level = mc.level;
        if (level == null) return;
        for (Entity e : level.entitiesForRendering()) {
            Admitted a = copy.get(e.getUUID());
            if (a != null && e.isAlive() && a.cacInstance instanceof TickableSoundInstance t) {
                mc.getSoundManager().queueTickingSound(t);
            }
        }
    }

    static void tick(Minecraft mc, boolean replace) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (lastLevel != level) {
            // Admitted entries are kept: CAC may already have asked for entities of the NEW level (pruned below if gone).
            releaseInstances();
            lastLevel = level;
        }
        if (lastReplace != replace) {
            releaseInstances(); // mode switched: instances differ in volume/pitch
            lastReplace = replace;
        }
        if (CritterAudioBridge.dragonflyType() == null || CritterAudioBridge.dragonflyLoop() == null) return;
        ACTIVE.values().removeIf(DragonflyLoopSoundInstance::isStopped);
        if (countdown-- > 0) return;
        countdown = SCAN_INTERVAL;
        scans++;

        Entity player = mc.player;
        List<LivingEntity> found = new ArrayList<>();
        Map<UUID, LivingEntity> present = new HashMap<>();
        for (Entity e : level.entitiesForRendering()) {
            if (e.getType() == CritterAudioBridge.dragonflyType() && e instanceof LivingEntity le && le.isAlive()) {
                present.put(le.getUUID(), le);
                if (!le.isSilent() && le.distanceToSqr(player) <= RANGE * RANGE) found.add(le);
            }
        }

        if (replace) {
            ADMITTED.entrySet().removeIf(en -> !present.containsKey(en.getKey()) && scans - en.getValue().sinceScan > ADMIT_GRACE);
            found.removeIf(le -> !ADMITTED.containsKey(le.getUUID()));
        } else {
            int max = CritterAudioBridge.dragonflyMax();
            found.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
            if (found.size() > max) found = new ArrayList<>(found.subList(0, max));
        }

        Map<UUID, LivingEntity> wanted = new HashMap<>();
        for (LivingEntity le : found) wanted.put(le.getUUID(), le);

        for (Map.Entry<UUID, DragonflyLoopSoundInstance> en : ACTIVE.entrySet()) {
            if (!wanted.containsKey(en.getKey())) en.getValue().release();
        }
        for (Map.Entry<UUID, LivingEntity> en : wanted.entrySet()) {
            // A released instance still fading out blocks a new one until it has stopped (no stacking).
            if (ACTIVE.containsKey(en.getKey())) continue;
            DragonflyLoopSoundInstance fresh = new DragonflyLoopSoundInstance(en.getValue(), CritterAudioBridge.dragonflyLoop(),
                    CritterAudioBridge.dragonflyVolume(), replace);
            ACTIVE.put(en.getKey(), fresh);
            // Same call CAC makes (SoundManager.queueTickingSound) so both start on the same engine tick.
            mc.getSoundManager().queueTickingSound(fresh);
        }
    }
}
