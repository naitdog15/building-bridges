package com.temog.notminelegacy.buildingbridges.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared constants + per-entity nest-anchor bookkeeping for the crocodilian nest-defense bridge
 * (Naturalist Alligator's native mechanic, and the new AM Crocodile/Caiman grafts).
 *
 * <p>Values below are a direct, deliberate reuse of the already-tuned {@code IRhinocerosBridge}
 * home-leash constants ({@code HOME_LEASH}, pursuit tick/range caps) and
 * {@code AMRhinocerosReturnHomeGoal}'s hysteresis band ({@code RETURN_TRIGGER}/{@code
 * RETURN_SETTLE}), adapted from a moving-{@code LivingEntity} anchor to a static
 * {@code BlockPos} nest anchor.
 *
 * <p>The anchor map is keyed by {@code entity.getId()} and never explicitly evicted — entries
 * for despawned entities are simply abandoned. This is a deliberate simplification (mirrors the
 * model-side {@code ConcurrentHashMap<Integer, AnimationState[]>} pattern used for Aerbunny):
 * the per-entry footprint is tiny (one {@code BlockPos}) and IDs are not meaningfully reused
 * within a session.
 */
public final class NestDefenseSupport {

    /** Detection range (blocks) for the proximity nest-defense goals — matches Naturalist's own native value. */
    public static final double NEST_SEARCH_RANGE = 10.0;

    /** Half-extent (blocks) of the "near an egg" box check — a 5x5x5 cube, matching Naturalist's native predicate. */
    public static final int NEST_PROXIMITY_HALF_EXTENT = 2;

    /** How far (blocks) to look for the mob's own nest when snapshotting an engagement anchor. */
    public static final int ANCHOR_SEARCH_RADIUS = 16;

    /** Farther than this from the nest anchor (blocks) → abandon the chase and head home. */
    public static final double HOME_LEASH = 16.0;

    /** Give up a pursuit after this many ticks even if still within leash range (30 s). */
    public static final int MAX_PURSUIT_TICKS = 600;

    /** Give up a pursuit if the target itself gets this far away (blocks), regardless of leash. */
    public static final double MAX_PURSUIT_RANGE = 40.0;

    /** Farther than this from the nest anchor (blocks) → start heading back. */
    public static final double RETURN_TRIGGER = 13.0;

    /** Once back within this (blocks) of the nest anchor → stop returning. */
    public static final double RETURN_SETTLE = 6.0;

    private static final Map<Integer, BlockPos> NEST_ANCHORS = new ConcurrentHashMap<>();

    private NestDefenseSupport() {}

    /** Records {@code anchor} as the nest this entity is currently defending/returning to. No-op if {@code anchor} is null. */
    public static void captureAnchor(Mob mob, @Nullable BlockPos anchor) {
        if (anchor != null) NEST_ANCHORS.put(mob.getId(), anchor.immutable());
    }

    /** The last-captured nest anchor for this entity, or null if it has never engaged nest defense. */
    @Nullable
    public static BlockPos getAnchor(Mob mob) {
        return NEST_ANCHORS.get(mob.getId());
    }

    /**
     * Creeper/Enderman are never valid nest-defense (or, for the tamed-Alligator veto, general
     * monster-target) acquisitions — required unconditionally by the user brief, enforced here
     * as a hardcoded check (belt) in addition to each species' ecosystem {@code neutral} list
     * (braces), so it can never be broken by a missing/edited datapack file.
     */
    public static boolean isExcludedFromNestAggro(LivingEntity target) {
        return target instanceof Creeper || target instanceof EnderMan || EcosystemTameGuard.isProtectedPet(target);
    }
}
