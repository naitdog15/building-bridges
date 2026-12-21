package com.temog.notminelegacy.buildingbridges.compat.quark;

import com.temog.notminelegacy.remnantstars.core.registry.RemnantStarsSounds;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

import org.violetmoon.quark.content.tools.entity.rang.AbstractPickarang;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Gives Quark's Pickarang (and its Flamerang subtype, since both extend
 * {@code AbstractPickarang}) an in-flight whoosh sound, which Quark itself never plays —
 * {@code AbstractPickarang} only ever calls {@code playSound} for throw/clank/spark/pickup,
 * never a continuous flight loop. Reuses RemnantStars' own {@code RemnantStarsSounds.BOOMERANG}
 * whoosh so both projectiles sound identical (the two mods now literally share that one sound
 * asset — see {@code assets/remnantstars/sounds.json}).
 *
 * <p>Forge 1.20.1 has no per-entity-tick event for non-living entities
 * ({@code LivingEvent.LivingTickEvent} only fires for {@code LivingEntity}, and Pickarang is a
 * plain {@code Projectile}), so this can't be driven the way e.g. TidalAccord's
 * {@code MermorphSoundHandler} drives Mermorphs. Instead this mirrors
 * {@code overdueoverhauls/minecart/events/MinecartTickHandler}: track live instances via
 * {@link EntityJoinLevelEvent}, drive them from a global {@link TickEvent.ServerTickEvent}
 * (Phase.END), and prune the tracking maps on leave-level / level-unload / found-dead so
 * nothing leaks.
 *
 * <p>A foreign entity class can't have fields added without a mixin (and this feature doesn't
 * need one), so the per-entity whoosh timer lives in an external map keyed by entity id instead
 * of on the entity itself.
 */
public final class QuarkPickarangWhooshEvents {

    private QuarkPickarangWhooshEvents() {}

    // Mirrors EntityMagicBoomerang's whoosh cadence: it accumulates `soundTimer` by
    // `limitedStrength` (its decaying float-strength, clamped to 1.0) every tick and fires past
    // a 3.0f threshold, with pitch = 1.0f / (rand*0.2f + 2.2f - limitedStrength). Pickarangs have
    // no float-strength/decay concept — they fly at a constant commit speed for their whole
    // flight — so they're treated as permanently at limitedStrength == 1.0f: the timer always
    // advances by exactly 1.0f/tick (whoosh fires every 3 ticks, same as the boomerang near the
    // start of its throw when float strength is still near max), and the pitch formula collapses
    // to 1.0f / (rand*0.2f + 1.2f) — the same spread the boomerang uses at full float strength.
    private static final float SOUND_INTERVAL = 3.0f;
    private static final float SOUND_VOLUME = 0.6f;

    /** Per-dimension tracked pickarang entity IDs — mirrors MinecartTickHandler's shape. */
    private static final Map<ResourceKey<Level>, Set<Integer>> TRACKED_IDS = new HashMap<>();

    /** Per-entity whoosh timers, keyed by entity id (can't add a field to a foreign class). */
    private static final Map<Integer, Float> SOUND_TIMERS = new HashMap<>();

    public static void register() {
        MinecraftForge.EVENT_BUS.register(QuarkPickarangWhooshEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!QuarkPickarangFeelToggle.on()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof AbstractPickarang<?> pickarang)) return;

        TRACKED_IDS.computeIfAbsent(level.dimension(), key -> new HashSet<>()).add(pickarang.getId());
    }

    @SubscribeEvent
    public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getEntity() instanceof AbstractPickarang<?> pickarang)) return;

        int id = pickarang.getId();
        Set<Integer> ids = TRACKED_IDS.get(level.dimension());
        if (ids != null) {
            ids.remove(id);
            if (ids.isEmpty()) {
                TRACKED_IDS.remove(level.dimension());
            }
        }
        SOUND_TIMERS.remove(id);
    }

    /** Belt-and-suspenders: clears an entire dimension's tracking in one shot if the level
     *  itself unloads (e.g. server shutdown) without every entity having fired a leave event. */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;

        Set<Integer> removed = TRACKED_IDS.remove(level.dimension());
        if (removed != null) {
            for (int id : removed) {
                SOUND_TIMERS.remove(id);
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        // Master switch off: stop whooshing. Leave/unload handlers keep pruning the tracking maps.
        if (!QuarkPickarangFeelToggle.on()) return;

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        for (ServerLevel level : server.getAllLevels()) {
            Set<Integer> ids = TRACKED_IDS.get(level.dimension());
            if (ids == null || ids.isEmpty()) continue;

            // Snapshot: a dead/untracked entity is pruned from `ids` mid-loop below, which
            // would throw ConcurrentModificationException against a live iterator — same
            // reasoning as MinecartTickHandler.onServerTick.
            for (int id : ids.toArray(new Integer[0])) {
                Entity entity = level.getEntity(id);
                if (!(entity instanceof AbstractPickarang<?> pickarang) || !pickarang.isAlive()) {
                    ids.remove(id);
                    SOUND_TIMERS.remove(id);
                    continue;
                }

                tickWhoosh(level, pickarang, id);
            }

            if (ids.isEmpty()) {
                TRACKED_IDS.remove(level.dimension());
            }
        }
    }

    private static void tickWhoosh(ServerLevel level, AbstractPickarang<?> pickarang, int id) {
        float timer = SOUND_TIMERS.getOrDefault(id, 0.0f) + 1.0f;

        if (timer > SOUND_INTERVAL) {
            Vec3 pos = pickarang.position();
            float pitch = 1.0f / (level.random.nextFloat() * 0.2f + 1.2f);
            level.playSound(null, pos.x, pos.y, pos.z,
                    RemnantStarsSounds.BOOMERANG.get(), SoundSource.PLAYERS, SOUND_VOLUME, pitch);
            timer %= SOUND_INTERVAL;
        }

        SOUND_TIMERS.put(id, timer);
    }
}
