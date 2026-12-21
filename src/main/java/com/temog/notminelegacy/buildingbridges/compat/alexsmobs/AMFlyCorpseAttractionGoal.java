package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import com.temog.notminelegacy.whatremains.WhatRemainsConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import com.temog.notminelegacy.whatremains.entity.DecayStage;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Draws AM's {@code alexsmobs:fly} toward nearby {@code whatremains:corpse} entities — the
 * "attracted to dead bodies" half of FX-27 (see
 * {@code data/buildingbridges/ecosystem/fly.json}'s {@code doc} block; the actual spawn-rate
 * boost near decomposing corpses lives in {@code WhatRemainsFlyCorpseEvents}, which also wires
 * this goal onto every fly).
 *
 * <p>{@code whatremains} is a first-party module bundled in this same jar (not an optional
 * external mod), so this imports {@link CorpseEntity} directly — the same precedent as
 * BuildingBridges' existing direct imports of {@code noaddedsugar} classes for the Aerbunny
 * bridge. Only {@code alexsmobs} needs a mod-presence gate (see {@code BuildingBridges}'s
 * {@code alexsmobs}-loaded block).
 *
 * <p>Attraction range scales with {@link DecayStage} rather than being flat — a fresh corpse
 * hasn't started smelling yet, mid/late decay is the peak "specifically decomposing ones" the
 * TODO calls out, and a bare skeleton has no flesh left at all to draw flies in or land on.
 *
 * <p><b>Landing, round 2 — explicit position pinning, not physics.</b> The first cut tried to keep
 * the fly genuinely resting on the corpse via real collision: re-asserting a small downward
 * velocity every tick so vanilla's own "blocked downward movement" detection (the thing that sets
 * {@code onGround} true) kept firing, the same mechanism gravity uses on any normal grounded mob —
 * necessary in the first place because AM's {@code FlyingMoveControl} is built with
 * {@code hoversInPlace=true}, which permanently disables real gravity the first time the fly ever
 * receives a flight command. In practice this was NOT stable: playtest showed visible bobbing and
 * the landed pose dropping out again within a couple of seconds even with no player nearby — the
 * one-tick-delayed, collision-timing-dependent feedback loop was too fragile to trust for something
 * that's supposed to just sit still.
 *
 * <p>This round drops physics out of the loop entirely for the landed state. Once
 * {@link #isTouchingCorpseSurface()} says the fly has arrived, {@link #beginLanding()} records a
 * fixed horizontal offset from the corpse (chosen once, not re-rolled) and every tick thereafter
 * {@link #pinToLandedSpot()} directly {@code setPos}'s the fly to {@code corpse position + that
 * offset} at a fixed height just above the corpse's own current {@code getBoundingBox().maxY}, and
 * zeroes its velocity — so it rides along if the corpse gets pushed, and cannot drift or bob no
 * matter what vanilla's own travel/move resolution does with a zero input. "Landed" itself is now
 * an explicit, goal-authoritative flag ({@link IAMFlyLandable}, added via
 * {@code AMFlyLandedStateMixin}) rather than a derivative of real {@code onGround()} — that flag is
 * synced entity data, so it's client-visible for free (what {@code AMFlyLandedFlutterMixin} and
 * that same state mixin's ambient-sound suppression key off), with no dependence on the
 * per-tick-fragile physics timing that caused the round-1 bug.
 *
 * <p>With physics decoupled, the only ways a fly ever un-lands are explicit ones: {@link
 * AMFlyCorpseFleeGoal} (registered at a higher priority) preempting this goal — scared off by a
 * nearby player/sound — the corpse becoming invalid/moving out of {@link #LANDED_LEASH_RANGE} in
 * {@link #isStillLanded()}, or (this goal's own {@link #panicScatter()}) the corpse visibly moving
 * even a little while the fly is still within that leash — a shove, a knockback, anything — which
 * reads as a startled scatter rather than a directed flee, since there's no specific threat to flee
 * FROM in that case. It never spontaneously reverts with no cause anymore.
 *
 * <p><b>Landed flies accelerate the corpse's own decay</b> ({@code corpseDecay.flyDecayBonusPerFly}
 * in {@code WhatRemainsConfig}, stacking per fly currently landed — see
 * {@link CorpseEntity#onFlyLanded()}/{@link CorpseEntity#onFlyUnlanded()}). {@link #beginLanding()}
 * and {@link #unland()} report those transitions directly to the corpse itself; the corpse's own
 * {@code tick()} is what actually applies the bonus. This is deliberately event-driven, not a
 * per-tick fly count scan on the corpse's side — the corpse already knows its exact landed-fly
 * count for free from these two calls.
 *
 * <p><b>Round 14 — inaccessible corpses drop out entirely.</b> {@link #isValidTarget} and
 * {@link #findCorpse()} both filter through {@link CorpseFlyAccessibility#isAccessible}: a corpse
 * that's fully submerged, sealed away from any open face, or too far below sea level no longer
 * counts as a valid target at all, regardless of decay stage/range. Since {@code isValidTarget} is
 * what both {@code canUse()} (while idle) and {@code canContinueToUse()} (while active) key off,
 * an engaged fly drops this goal — and, via that, un-lands and falls through to whatever wander
 * goal sits below it in the selector — the moment its corpse goes inaccessible, with no special
 * "return to wander" step needed here. Recovery is symmetric and equally automatic: once the
 * corpse becomes accessible again, the next periodic {@link #findCorpse()} re-scan simply finds it
 * again like any other candidate.
 */
public class AMFlyCorpseAttractionGoal extends Goal {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Widest range a decomposing corpse can pull a fly in from. */
    private static final double MAX_ATTRACTION_RANGE = 24.0D;
    /** Once this close, the fly stops beelining and just hovers/jitters near the corpse. */
    private static final double HOVER_RANGE = 2.5D;
    /** Landed state is abandoned once the fly (or the corpse, if pushed) drifts past this. */
    private static final double LANDED_LEASH_RANGE = HOVER_RANGE * 2.0D;
    private static final double MOVE_SPEED = 1.0D;
    private static final int PATH_RECALC_INTERVAL = 20;
    /** How often canUse() re-scans for a (possibly different/closer) corpse while idle — a real,
     *  fairly wide (24-block) entity scan, so it's jittered (see {@link #armRetarget()}) rather
     *  than a flat interval: many flies constructed close together in time would otherwise have
     *  this expire on the exact same tick, bursting several wide scans at once instead of spreading
     *  them out — a real, avoidable source of a periodic tick hiccup with several flies in a world. */
    private static final int RETARGET_INTERVAL = 60;
    private static final int RETARGET_JITTER = 20;
    /** Corpse movement (blocks, squared) since the last tick that counts as "moved" and triggers
     *  {@link #panicScatter()} — tight enough to catch a shove but not raw per-tick float noise. */
    private static final double PANIC_MOVE_THRESHOLD_SQ = 0.02D * 0.02D;
    private static final double PANIC_SPEED = 1.2D;
    /** 1-in-N chance per idle check that a hover jitter is aimed at the corpse's own surface
     *  (a landing attempt) instead of an airborne point above it. */
    private static final int LAND_ATTEMPT_ODDS = 3;
    /** How close (vertically, blocks) counts as "touching" the corpse's top surface for landing —
     *  purely geometric, no collision/onGround dependency (see class javadoc). */
    private static final double LAND_TOUCH_TOLERANCE = 0.3D;
    /** How far (blocks) the fly sinks below the corpse's own top surface once landed — a fly has
     *  no weight to speak of, so it nestles into fur/clothing rather than resting flush on top of
     *  it (which reads as floating just above the body instead of sitting on it). */
    private static final double LAND_SINK_DEPTH = 0.18D;

    private final EntityFly fly;
    private final IAMFlyLandable landable;

    @Nullable
    private CorpseEntity corpse;
    private int recalcCooldown;
    private int retargetCooldown;
    /** Horizontal offset from the corpse, chosen once on landing and reused every tick so the fly
     *  stays pinned at the SAME spot (and rides along if the corpse gets pushed) instead of
     *  visibly jumping to a freshly re-rolled point. */
    @Nullable
    private Vec3 landOffset;
    /** The corpse's own position as of the last landed tick — compared against its CURRENT
     *  position each tick to detect "the corpse moved" and trigger {@link #panicScatter()}. */
    @Nullable
    private Vec3 lastCorpsePos;

    public AMFlyCorpseAttractionGoal(EntityFly fly) {
        this.fly = fly;
        this.landable = (IAMFlyLandable) fly;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    /** The corpse currently being courted, or null — read by {@link AMFlyCorpseFleeGoal} to scope
     *  itself to corpse-attracted flies only. */
    @Nullable
    public CorpseEntity getCorpse() {
        return corpse;
    }

    /** Whether the fly is currently settled onto the corpse — read by {@link AMFlyCorpseFleeGoal}
     *  to pick between its two wake-up trigger radii (see that goal's javadoc). */
    public boolean isLanded() {
        return landable.buildingbridges$isLandedOnCorpse();
    }

    @Override
    public boolean canUse() {
        if (!FlyConfig.bridgeEnabled()) {
            return false;
        }
        if (retargetCooldown-- > 0) {
            return isValidTarget(corpse);
        }
        armRetarget();
        CorpseEntity found = findCorpse();
        if (found != null && found != corpse) {
            LOGGER.debug("[WhatRemains/Fly] fly {} acquired corpse {} as attraction target", fly.getId(), found.getId());
        }
        corpse = found;
        return corpse != null;
    }

    /** Resets the retarget cooldown with a small random jitter on top of the base interval — see
     *  {@link #RETARGET_INTERVAL}'s javadoc for why a flat interval isn't used. */
    private void armRetarget() {
        retargetCooldown = RETARGET_INTERVAL + fly.getRandom().nextInt(RETARGET_JITTER);
    }

    @Override
    public boolean canContinueToUse() {
        if (!FlyConfig.bridgeEnabled()) {
            return false;
        }
        return isValidTarget(corpse);
    }

    @Override
    public void start() {
        recalcCooldown = 0;
    }

    @Override
    public void stop() {
        // unland() must run BEFORE any corpse-nulling below — it needs the live reference to
        // decrement that corpse's landed-fly count if this fly was actually landed on it.
        unland();
        if (!FlyConfig.bridgeEnabled()) {
            fly.getNavigation().stop();
        }
        // Round 16 — only discard the target when it's actually gone bad, not on every stop().
        // stop() also fires when AMFlyCorpseFleeGoal (priority -1, strictly above this goal's 0)
        // PREEMPTS this goal mid-approach/mid-hover — which vanilla's GoalSelector does the instant
        // the player so much as steps near the corpse (AMFlyCorpseFleeGoal's trigger is a >0.1-block
        // player movement within 2-4 blocks), i.e. exactly the behaviour of someone standing there
        // watching to see whether a fly lands. Nulling corpse unconditionally here meant every such
        // interruption threw away all progress and forced a fresh 24-block findCorpse() rescan once
        // control returned, instead of resuming the same corpse — approach/landing could be reset
        // indefinitely by a player simply staying nearby to observe it, which reads identically to
        // "flies don't land" even though the goal itself was working. Keeping the still-valid target
        // costs nothing: isValidTarget() is re-checked on every canUse()/canContinueToUse() anyway,
        // so a corpse that truly did go bad while this goal was stopped is still caught immediately.
        if (corpse == null || !isValidTarget(corpse)) {
            corpse = null;
            // So a resumed approach after a genuinely lost target re-scans immediately instead of
            // waiting out a cooldown that started before the interruption.
            retargetCooldown = 0;
        }
    }

    @Override
    public void tick() {
        if (corpse == null) return;

        if (isLanded()) {
            if (isStillLanded()) {
                if (hasCorpseMoved()) {
                    panicScatter();
                    return;
                }
                pinToLandedSpot();
                lastCorpsePos = corpse.position();
                return;
            }
            unland();
        }

        double distSq = fly.distanceToSqr(corpse);
        if (distSq > HOVER_RANGE * HOVER_RANGE) {
            if (recalcCooldown-- <= 0) {
                recalcCooldown = PATH_RECALC_INTERVAL;
                fly.getNavigation().moveTo(corpse.getX(), corpse.getY() + 0.5D, corpse.getZ(), MOVE_SPEED);
            }
        } else if (fly.getNavigation().isDone()) {
            if (isTouchingCorpseSurface()) {
                beginLanding();
                return;
            }
            if (fly.getRandom().nextInt(10) == 0) {
                Vec3 target = pickHoverOrLandingSpot();
                fly.getNavigation().moveTo(target.x, target.y, target.z, MOVE_SPEED);
            }
        }
    }

    /** Purely geometric arrival check — no collision/onGround dependency (see class javadoc). */
    private boolean isTouchingCorpseSurface() {
        return fly.getY() <= corpse.getBoundingBox().maxY + LAND_TOUCH_TOLERANCE;
    }

    private void beginLanding() {
        landOffset = new Vec3(fly.getX() - corpse.getX(), 0.0D, fly.getZ() - corpse.getZ());
        lastCorpsePos = corpse.position();
        landable.buildingbridges$setLandedOnCorpse(true);
        corpse.onFlyLanded();
        pinToLandedSpot();
        LOGGER.debug("[WhatRemains/Fly] fly {} landed on corpse {}", fly.getId(), corpse.getId());
    }

    /** True when the corpse has visibly moved since the last landed tick — a push, a knockback,
     *  anything — triggering {@link #panicScatter()} rather than the fly silently riding along. */
    private boolean hasCorpseMoved() {
        return lastCorpsePos != null && corpse.position().distanceToSqr(lastCorpsePos) > PANIC_MOVE_THRESHOLD_SQ;
    }

    /** A brief startled scatter, distinct from {@link AMFlyCorpseFleeGoal}'s flee — there's no
     *  specific threat to flee FROM here, just the ground moving underfoot. Un-lands (same cleanup
     *  as any other un-land) and darts a short distance off in a random direction with an upward
     *  bias; normal hover/re-approach resumes on its own from there, no separate return-timer
     *  needed since nothing is actively being avoided. */
    private void panicScatter() {
        unland();
        double angle = fly.getRandom().nextDouble() * Math.PI * 2.0D;
        double dist = 1.5D + fly.getRandom().nextDouble() * 1.5D;
        double upward = 0.5D + fly.getRandom().nextDouble();
        Vec3 target = fly.position().add(Math.cos(angle) * dist, upward, Math.sin(angle) * dist);
        fly.getNavigation().moveTo(target.x, target.y, target.z, PANIC_SPEED);
    }

    /** Forcibly holds the fly at its fixed landing offset every tick — see class javadoc for why
     *  this is a direct position/velocity set rather than physics-driven. */
    private void pinToLandedSpot() {
        if (landOffset == null) {
            landOffset = Vec3.ZERO;
        }
        fly.setPos(corpse.getX() + landOffset.x, landedSurfaceY(), corpse.getZ() + landOffset.z);
        fly.setDeltaMovement(Vec3.ZERO);
    }

    /** The Y a landed fly rests at — sunk into the corpse's own bounding box, not flush on top of
     *  it (see {@link #LAND_SINK_DEPTH}). */
    private double landedSurfaceY() {
        return corpse.getBoundingBox().maxY - LAND_SINK_DEPTH;
    }

    private void unland() {
        // Guard on the flag itself, not just "was corpse non-null" — stop() calls this
        // unconditionally on every interruption, including ones where the fly was never actually
        // landed (still approaching/hovering), and that must NOT decrement a count that was never
        // incremented for this fly.
        if (corpse != null && landable.buildingbridges$isLandedOnCorpse()) {
            corpse.onFlyUnlanded();
        }
        landable.buildingbridges$setLandedOnCorpse(false);
        landOffset = null;
        lastCorpsePos = null;
    }

    /** True while landed AND still actually near the corpse (it may have been pushed away). */
    private boolean isStillLanded() {
        return corpse != null && corpse.isAlive()
                && fly.distanceToSqr(corpse) <= LANDED_LEASH_RANGE * LANDED_LEASH_RANGE;
    }

    /** Mirrors the old idle hover jitter, but sometimes aims squarely at the corpse's own top
     *  surface instead of a random point in the air above it — that's the landing attempt. */
    private Vec3 pickHoverOrLandingSpot() {
        if (fly.getRandom().nextInt(LAND_ATTEMPT_ODDS) == 0) {
            double footprint = corpse.getBbWidth() * 0.6D;
            double ox = (fly.getRandom().nextDouble() - 0.5D) * footprint;
            double oz = (fly.getRandom().nextDouble() - 0.5D) * footprint;
            return new Vec3(corpse.getX() + ox, landedSurfaceY(), corpse.getZ() + oz);
        }
        Vec3 jitter = new Vec3(
                (fly.getRandom().nextDouble() - 0.5D) * 2.0D,
                (fly.getRandom().nextDouble() - 0.5D),
                (fly.getRandom().nextDouble() - 0.5D) * 2.0D);
        return corpse.position().add(jitter).add(0.0D, 0.5D, 0.0D);
    }

    private boolean isValidTarget(@Nullable CorpseEntity candidate) {
        if (candidate == null || !candidate.isAlive()) return false;
        double range = attractionRange(candidate.getDecayStage());
        if (range <= 0.0D || fly.distanceToSqr(candidate) > range * range) return false;
        // Re-checked every tick this goal is active (canContinueToUse calls this too), not just on
        // retarget — so a corpse that goes underwater/sealed/too-deep mid-approach or mid-landing
        // drops out the same tick, and one that recovers is naturally picked back up by the next
        // findCorpse() scan below rather than needing a dedicated "recovery" path.
        return CorpseFlyAccessibility.isAccessible(candidate);
    }

    @Nullable
    private CorpseEntity findCorpse() {
        AABB box = fly.getBoundingBox().inflate(MAX_ATTRACTION_RANGE);
        List<CorpseEntity> candidates = fly.level().getEntitiesOfClass(CorpseEntity.class, box,
                c -> c.isAlive() && attractionRange(c.getDecayStage()) > 0.0D
                        && CorpseFlyAccessibility.isAccessible(c));

        CorpseEntity nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (CorpseEntity candidate : candidates) {
            double range = attractionRange(candidate.getDecayStage());
            double distSq = fly.distanceToSqr(candidate);
            if (distSq <= range * range && distSq < nearestDistSq) {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /** Range (blocks) a corpse in this stage can pull a fly in from; 0 = not attractive at all.
     *  Public — {@code WhatRemainsFlyCorpseEvents} reuses this exact function so a freshly-spawned
     *  fly is always placed within its own catchment range, not just an arbitrary fixed radius. */
    public static double attractionRange(DecayStage stage) {
        // TESTING ONLY (WhatRemainsConfig.debugFliesIgnoreDecayStage) — every corpse maximally
        // attractive regardless of stage, so attraction/landing can be tested without waiting for
        // real decay. Must be reverted to normal (config false) before anything ships.
        if (WhatRemainsConfig.debugFliesIgnoreDecayStage) {
            return MAX_ATTRACTION_RANGE;
        }
        return switch (stage) {
            case FRESH -> 0.0D;
            case EARLY_DECAY -> 12.0D;
            // ADVANCED_DECAY is the OLD SKELETAL stage (same fraction/position, renamed — see
            // DecayStage's header comment) and still has real flesh remnants (CorpseRenderState's
            // ENDPOINTS[4] is unchanged from what old SKELETAL used), so it keeps the same full
            // attraction range MID/LATE decay have — only the true, newly-added bare-exoskeleton
            // SKELETAL stage below has nothing left to draw a fly in.
            case MID_DECAY, LATE_DECAY, ADVANCED_DECAY -> MAX_ATTRACTION_RANGE;
            // No flesh left to draw flies once truly skeletal (bare exoskeleton, no flesh at all) —
            // not attractive at all. Also enforced independently at the shared accessibility gate
            // (CorpseFlyAccessibility#isAccessible), which additionally covers landing/spawning.
            case SKELETAL, COLLAPSE -> 0.0D;
        };
    }
}
