package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * Shared alt-locomotion math and gating for {@code CockroachFlightWanderGoal} and
 * {@code CockroachWallClimbGoal} — plan §1 "Shared foundation" and "Cost model", implemented once
 * here so both lanes (and the movement-state mixin) read the exact same veto/continue/cost rules.
 * Frozen after SCAFFOLD; a lane that needs a change here reports it instead of editing it. The
 * 2026-09-27 light-rule pass (user spec: "ONLY fly and wall climb if pos and destination light
 * value is &lt;5; release same as fleeing if &gt;5") is a directly-authorized exception to that
 * freeze, adding {@link #ALT_START_MAX_LIGHT_EXCLUSIVE}/{@link #ALT_RELEASE_LIGHT_ABOVE} and their
 * {@link #isDarkEnoughToStart}/{@link #isTooBrightToContinue} helpers — consumed by both lanes' own
 * start/continue gates here, and by the flight planner's/climb pathing's own destination-cell
 * checks.
 */
public final class CockroachAltLocomotion {

    /**
     * Derived from vanilla {@code LivingEntity.travel}/{@code MoveControl}: a mob's ground distance
     * per tick is about {@code WALK_TRAVEL_FACTOR * (speedModifier * MOVEMENT_SPEED)^2} (plan's
     * recon note). Roach {@code MOVEMENT_SPEED} is 0.35, so plain walking is about 0.27 blocks/tick
     * (5.4 b/s) — this constant is that proportionality factor, not a per-mob number.
     */
    public static final double WALK_TRAVEL_FACTOR = 2.2026D;

    private CockroachAltLocomotion() {}

    /** {@code WALK_TRAVEL_FACTOR * (speedModifier * MOVEMENT_SPEED)^2}. */
    public static double walkBlocksPerTick(Mob mob, double speedModifier) {
        double speed = speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED);
        return WALK_TRAVEL_FACTOR * speed * speed;
    }

    /** The shared -50% (config-scaled) alt-locomotion speed cap in blocks/tick. Every alt goal
     *  clamps its own steering to this via {@link #clampSpeed}. */
    public static double altBlocksPerTick(Mob mob) {
        return walkBlocksPerTick(mob, 1.0D) * CockroachConfig.ALT_LOCOMOTION_SPEED_SCALE.get();
    }

    /**
     * Plan §1's veto set — whether an alt-locomotion goal (flight, wall climb) may START this tick.
     * Checked cheap-to-expensive, exactly in the plan's order, so a roach vetoed on plain state
     * never reaches the per-level swarm-pressure check or a navigation/cooldown query. The
     * 2026-09-27 user light rule's own-position half ({@link #isDarkEnoughToStart}) is inserted
     * right before the population veto — one block-light lookup is still cheaper than the
     * per-level loaded-roach count that follows it, so the cheap-to-expensive ordering holds. The
     * rule's destination half (landing cell / mantle top / perch position / base cell) is each
     * lane's own job: {@code CockroachFlightPlanner} and {@code CockroachWallClimbPathing}.
     */
    public static boolean canStartAltWander(EntityCockroach roach) {
        if (!(roach.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        CockroachMovementState state = (CockroachMovementState) roach;
        if (state.buildingbridges$getMoveMode() != CockroachMoveMode.WALK || !roach.onGround()) {
            return false;
        }
        if (roach.isInWater() || roach.isInLava() || roach.isPassenger() || roach.isVehicle()
                || roach.isInLove() || roach.isDancing()) {
            return false;
        }
        if (((CockroachHeldState) roach).buildingbridges$isHeldBySpider()
                || ((CockroachBurrowState) roach).buildingbridges$isBurrowing()) {
            return false;
        }
        if (((CockroachShelterActivityState) roach).buildingbridges$isPursuingBbShelterOrSite()) {
            return false;
        }
        if (state.buildingbridges$isFleeingOrHurt() || state.buildingbridges$hasNonIdleRunningGoal()) {
            return false;
        }
        if (!isDarkEnoughToStart(serverLevel, roach.blockPosition())) {
            return false;
        }
        if (isAltWanderPopulationVetoed(serverLevel)) {
            return false;
        }
        return roach.getNavigation().isDone()
                && serverLevel.getGameTime() >= state.buildingbridges$getAltCooldownUntil();
    }

    /**
     * FD3 (2026-09-27 fix pass, FIX-PLAN §1.4): replaces the old hard-coded
     * {@code isSwarming() || isExiled()} veto (">50 loaded roaches") with a configurable population
     * cap — default 56 (user-set 2026-09-27),
     * (the old hard veto was 50). Shared by {@link #canStartAltWander} and
     * {@code CockroachWallClimbGoal#canContinueApproach}, so flight and wall climb are both gated by
     * the same single cap.
     */
    public static boolean isAltWanderPopulationVetoed(ServerLevel level) {
        return CockroachSwarmPressure.countLoadedCockroaches(level)
                > CockroachConfig.ALT_WANDER_MAX_LOADED_ROACHES.get();
    }

    /**
     * Plan §1's "Continue" check — whether an already-running alt goal for {@code expected} may
     * keep going this tick. Alive, still the goal's own mode, and every state veto that also gates
     * starting (hold, burrow/camp, shelter pursuit, fleeing/hurt, water) still passes. Deliberately
     * does not re-check {@code onGround()}, the ground-nav/cooldown gate or the swarm/exile gate —
     * those are start-only per the plan; an alt goal already airborne or on a wall is expected to
     * leave {@code onGround()} and is not re-metered by the swarm/cooldown gates mid-flight/climb.
     *
     * <p>2026-09-27 user light rule: also returns {@code false} once the roach's OWN current block
     * brightens past {@link #isTooBrightToContinue} — the caller's goal {@code stop()} then calls
     * {@link CockroachMovementState#buildingbridges$forceWalk()}, the exact same drop used on
     * flee/hurt, so a flying or wall-climbing roach that flies/climbs into a lit area releases
     * mid-air/mid-wall instead of pressing on. Checked here (not the movement-state mixin's own
     * safety tick) so both lanes' {@code canContinueToUse()} pick it up for free.
     */
    public static boolean shouldContinueAlt(EntityCockroach roach, CockroachMoveMode expected) {
        if (!roach.isAlive()) {
            return false;
        }
        CockroachMovementState state = (CockroachMovementState) roach;
        if (state.buildingbridges$getMoveMode() != expected) {
            return false;
        }
        if (((CockroachHeldState) roach).buildingbridges$isHeldBySpider()
                || ((CockroachBurrowState) roach).buildingbridges$isBurrowing()) {
            return false;
        }
        if (((CockroachShelterActivityState) roach).buildingbridges$isPursuingBbShelterOrSite()) {
            return false;
        }
        if (state.buildingbridges$isFleeingOrHurt()) {
            return false;
        }
        if (isTooBrightToContinue(roach.level(), roach.blockPosition())) {
            return false;
        }
        return !roach.isInWater();
    }

    /**
     * Plan §1 Cost model: true when the roach's ground path to {@code target} is no more than
     * {@code 1 / altLocomotionSpeedScale} times longer (in nodes) than {@code altRouteLength} — i.e.
     * walking there is not meaningfully slower than the alt route, so the alt route is not a
     * genuine shortcut. Callers gate this behind {@code altWanderRequireWalkAdvantage} themselves;
     * this method only answers the raw comparison.
     */
    public static boolean walkIsAtLeastAsFast(Mob roach, BlockPos target, double altRouteLength) {
        Path walkPath = roach.getNavigation().createPath(target, 0);
        if (walkPath == null || !walkPath.canReach()) {
            return false;
        }
        double speedScale = CockroachConfig.ALT_LOCOMOTION_SPEED_SCALE.get();
        return walkPath.getNodeCount() <= altRouteLength / speedScale;
    }

    /** Hard velocity-magnitude cap to {@link #altBlocksPerTick}. Air drag (0.91 h / 0.98 v) and wall
     *  contact differ from ground drag, so an alt goal's own steering controller (AM's
     *  {@code FlightMoveController}, the climb goal's hand-written velocity) can otherwise exceed
     *  the intended -50% pace; every alt goal calls this after its own steering tick. */
    public static void clampSpeed(Mob roach) {
        Vec3 motion = roach.getDeltaMovement();
        double max = altBlocksPerTick(roach);
        double lengthSqr = motion.lengthSqr();
        if (lengthSqr > 0.0D && lengthSqr > max * max) {
            roach.setDeltaMovement(motion.scale(max / Math.sqrt(lengthSqr)));
        }
    }

    /** Plan D12: alt goals never fire for, and drop out of, sun-exposed targets/positions. */
    public static boolean isSunExposed(Level level, BlockPos pos) {
        return level.isDay() && level.canSeeSky(pos);
    }

    /**
     * 2026-09-27 user light rule: a START (own position, flight landing cell, climb base/mantle-top/
     * perch cell) is only allowed strictly below this light value. Separate from, and on top of,
     * {@link #isSunExposed} — a spot can be night-dark and still fail this (a lit room) or be
     * un-sun-exposed and still fail this (a torch-lit cave).
     */
    public static final int ALT_START_MAX_LIGHT_EXCLUSIVE = 5;

    /**
     * 2026-09-27 user light rule: an already-running wander RELEASES once its own position's light
     * is strictly above this value. Deliberately the same numeral as
     * {@link #ALT_START_MAX_LIGHT_EXCLUSIVE} rather than {@code ALT_START_MAX_LIGHT_EXCLUSIVE - 1}:
     * a light value of exactly 5 is a dead zone that neither {@link #isDarkEnoughToStart} nor
     * {@link #isTooBrightToContinue} accepts, so a wander already running at light 5 keeps running
     * (it only started somewhere strictly below 5) but a NEW wander can't start at exactly 5 either
     * — this hysteresis band is intentional, not an off-by-one.
     */
    public static final int ALT_RELEASE_LIGHT_ABOVE = 5;

    /**
     * True when {@code pos} is dark enough to START an alt-locomotion wander — strictly below
     * {@link #ALT_START_MAX_LIGHT_EXCLUSIVE}. Uses {@link Level#getMaxLocalRawBrightness}, which is
     * time-of-day aware; raw {@code LightLayer.SKY} alone is NEVER used here, since it reads 15
     * under open sky even at night and would let every alt goal fire in bright moonlight-adjacent
     * open air. Callers pass the roach's own {@code blockPosition()} for the start-position half of
     * the rule, and their own candidate cell (landing cell, mantle top, perch position, base cell)
     * for the destination half.
     */
    public static boolean isDarkEnoughToStart(Level level, BlockPos pos) {
        return level.getMaxLocalRawBrightness(pos) < ALT_START_MAX_LIGHT_EXCLUSIVE;
    }

    /**
     * True when {@code pos} is bright enough to RELEASE an already-running alt-locomotion wander —
     * strictly above {@link #ALT_RELEASE_LIGHT_ABOVE}. Same brightness source as
     * {@link #isDarkEnoughToStart} ({@link Level#getMaxLocalRawBrightness}, time-of-day aware).
     */
    public static boolean isTooBrightToContinue(Level level, BlockPos pos) {
        return level.getMaxLocalRawBrightness(pos) > ALT_RELEASE_LIGHT_ABOVE;
    }

    /** Stamps the shared post-wander cooldown ({@code altWanderCooldownTicks}) — every alt goal's
     *  {@code stop()} calls this once it has genuinely finished a wander. A mid-wander veto drop is
     *  handled separately by {@link CockroachMovementState#buildingbridges$forceWalk()}, which owns
     *  the mode side of that; this method only ever stamps the cooldown. No-op off the server
     *  thread. */
    public static void finishAltWander(EntityCockroach roach) {
        if (roach.level() instanceof ServerLevel serverLevel) {
            ((CockroachMovementState) roach).buildingbridges$setAltCooldownUntil(
                    serverLevel.getGameTime() + CockroachConfig.ALT_WANDER_COOLDOWN_TICKS.get());
        }
    }
}
