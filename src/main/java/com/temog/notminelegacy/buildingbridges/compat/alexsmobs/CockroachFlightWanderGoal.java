package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.github.alexthe666.alexsmobs.entity.ai.FlightMoveController;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Feature 4 (flight) — plan §1/§4.3. Priority 6 (tie with {@code RandomStrollGoal}, added after it
 * — H1). Idle-wander only: a roach that is fleeing, hurt, held, burrowing/camping, pursuing a BB
 * shelter/ootheca site, or already running any other non-idle goal never gets past
 * {@link CockroachAltLocomotion#canStartAltWander}.
 *
 * <p><b>D8</b> — the roach's real navigator and {@code MoveControl} are never touched. {@link #flyNav}
 * is a private, standalone {@link FlyingPathNavigation} that is never installed on the mob (it only
 * ever answers {@code createPath}/{@code canReach} queries via {@link CockroachFlightPlanner}), and
 * {@link #flightController} is AM's own {@link FlightMoveController}, likewise never installed —
 * this goal calls {@code setWantedPosition}/{@code tick()} on it by hand each tick and then clamps
 * the result. <b>D9</b> — babies never fly (their wings are hidden by AM anyway).
 *
 * <h3>Phases</h3>
 * <ol>
 *   <li>{@code TAKEOFF} (4 ticks) — a short vertical pop, then a gentle climb-out.</li>
 *   <li>{@code CRUISE} — follow {@link CockroachFlightPlanner.FlightPlan#flyPath()} node by node
 *       toward the landing cell; a stuck or over-time flight either glides into {@code LAND} (close
 *       enough) or aborts (falls — AM's cockroach is fall-immune).</li>
 *   <li>{@code LAND} — steer down onto the landing cell at a halved speed cap; touching down (or
 *       close enough) hands off to {@code WALK} and gravity takes it the rest of the way.</li>
 * </ol>
 * The client-side wing/body/leg pose is entirely {@link CockroachFlightModelMixin}'s job, driven
 * purely off the synced move-mode byte — this goal never touches the model.
 */
public class CockroachFlightWanderGoal extends Goal {

    /** Ticks spent in {@code TAKEOFF} before moving on to {@code CRUISE}. */
    private static final int TAKEOFF_TICKS = 4;
    /** Vertical pop on {@code TAKEOFF}'s very first tick. */
    private static final double TAKEOFF_LIFT_VY = 0.22D;
    /** Held vertical speed for the rest of {@code TAKEOFF}. */
    private static final double TAKEOFF_HOLD_VY = 0.12D;

    /** {@code FlightMoveController}'s own {@code speedModifier} while cruising toward a path node. */
    private static final float CRUISE_SPEED_MODIFIER = 1.0F;
    /** "Arrived at this node" tolerance, horizontal... */
    private static final double CRUISE_NODE_ARRIVAL_HORIZONTAL = 0.45D;
    /** ...and vertical. */
    private static final double CRUISE_NODE_ARRIVAL_VERTICAL = 0.5D;
    /** A path node's steering point sits this far above its block (plan §1). */
    private static final double NODE_STEER_Y_OFFSET = 0.35D;

    /** Stuck check: the remaining distance to the landing cell must improve by at least this much
     *  (blocks)... */
    private static final double STUCK_MIN_IMPROVEMENT = 0.1D;
    /** ...within this many ticks, or the flight aborts. */
    private static final int STUCK_TIMEOUT_TICKS = 30;
    /** At {@code flightMaxTicks}, a roach within this many blocks (vertically) above the landing
     *  cell glides into {@code LAND} instead of aborting outright. */
    private static final double MAX_TICKS_LAND_THRESHOLD = 1.5D;

    private static final float LAND_SPEED_MODIFIER = 1.0F;
    /** The {@code LAND} steering point sits this far above the landing cell (plan §1). */
    private static final double LAND_TARGET_Y_OFFSET = 0.1D;
    /** {@code LAND} halves the shared alt-locomotion speed cap ("with the cap halved again"). */
    private static final double LAND_SPEED_CAP_SCALE = 0.5D;
    /** Close enough to the landing point to hand off to {@code WALK} even without {@code onGround()}. */
    private static final double LAND_ARRIVAL_DIST = 0.3D;

    /** {@code LAND} has no arrival timeout of its own otherwise — a target pinned just inside
     *  {@code FlightMoveController}'s own thrust-cutoff radius ({@code getBoundingBox().getSize()},
     *  about 0.37 for this roach — already past {@link #LAND_ARRIVAL_DIST}'s 0.3, so the
     *  controller has stopped steering toward it but the arrival check still hasn't fired) or
     *  blocked by a ledge lip can hover there indefinitely (NoGravity, {@code markAltDriven()}
     *  every tick keeps the orphan guard satisfied). Mirrors CRUISE's own stuck check, just
     *  tighter, since LAND's approach is already short. */
    private static final double LAND_STUCK_MIN_IMPROVEMENT = 0.05D;
    private static final int LAND_STUCK_TIMEOUT_TICKS = 10;
    /** Hard cap regardless of progress, so a LAND that keeps "improving" by tiny amounts still
     *  ends eventually. */
    private static final int LAND_MAX_TICKS = 40;

    private final EntityCockroach roach;
    /** Standalone, never installed on the mob — D8. */
    private final FlyingPathNavigation flyNav;
    /** AM's own flying steering controller, likewise never installed — D8. */
    private final FlightMoveController flightController;

    private long nextRollGameTime = Long.MIN_VALUE;

    private Phase phase = Phase.DONE;
    private CockroachFlightPlanner.FlightPlan plan;
    private int ticksInPhase;
    private int totalFlightTicks;
    private double bestRemainingDist = Double.MAX_VALUE;
    private int lastImproveTick;
    /** {@code LAND}'s own stuck tracker (mirrors the CRUISE fields above, scoped to this phase
     *  only — see {@link #LAND_STUCK_MIN_IMPROVEMENT}). */
    private double landBestRemainingDist;
    private int landLastImproveTick;

    public CockroachFlightWanderGoal(EntityCockroach roach) {
        this.roach = roach;
        this.flyNav = new FlyingPathNavigation(roach, roach.level());
        this.flyNav.setCanFloat(false);
        this.flyNav.setCanOpenDoors(false);
        this.flightController = new FlightMoveController(roach, 1.0F, false, false);
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (!CockroachConfig.FLIGHT_ENABLED.get() || this.roach.isBaby()) {
            return false;
        }
        if (!CockroachAltLocomotion.canStartAltWander(this.roach)) {
            // Covers the user light rule's start-position half (own block light strictly below
            // CockroachAltLocomotion.ALT_START_MAX_LIGHT_EXCLUSIVE), among the plan's other vetoes.
            return false;
        }
        long gameTime = ((ServerLevel) this.roach.level()).getGameTime();
        if (gameTime < this.nextRollGameTime) {
            return false;
        }
        this.nextRollGameTime = gameTime + CockroachConfig.ALT_WANDER_ROLL_INTERVAL_TICKS.get()
                + this.roach.getId() % 7;
        if (this.roach.getRandom().nextDouble() >= CockroachConfig.FLIGHT_CHANCE.get()) {
            return false;
        }
        // find() covers the light rule's destination half — every landing cell it returns is
        // already strictly below ALT_START_MAX_LIGHT_EXCLUSIVE.
        this.plan = CockroachFlightPlanner.find(this.roach, this.flyNav);
        return this.plan != null;
    }

    /**
     * This goal steers/clamps velocity and advances several tick-counted timers every tick it runs
     * (TAKEOFF's lift, CRUISE's node-arrival and stuck checks, LAND's own arrival/stuck checks) —
     * the same every-tick-driving shape {@code AMRhinocerosSleepGoal#requiresUpdateEveryTick()}
     * documents needing this override for. Without it, {@code Mob#serverAiStep}'s
     * {@code (server tick + id) % 2} stagger only calls {@link #tick()} on every other game tick
     * (see {@code GoalSelector#tickRunningGoals}), which would halve the effective flight speed and
     * double every tick-counted duration (TAKEOFF, {@code flightMaxTicks}, the stuck timeouts) in
     * practice while coasting on plain air drag in between.
     */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        // shouldContinueAlt deliberately never re-checks onGround() (see its own javadoc), so
        // TAKEOFF's mid-air ticks need no special case here. It also carries the user light rule's
        // release half — a roach that flies into a lit-up cell (own position, any phase) returns
        // false here, and stop() below drops it out of the air exactly like a flee/hurt abort.
        return this.phase != Phase.DONE
                && CockroachAltLocomotion.shouldContinueAlt(this.roach, CockroachMoveMode.FLY);
    }

    @Override
    public void start() {
        this.phase = Phase.TAKEOFF;
        this.ticksInPhase = 0;
        this.totalFlightTicks = 0;
        this.bestRemainingDist = Double.MAX_VALUE;
        this.lastImproveTick = 0;
        ((CockroachMovementState) this.roach).buildingbridges$setMoveMode(CockroachMoveMode.FLY, Direction.DOWN);
    }

    @Override
    public void stop() {
        if (((CockroachMovementState) this.roach).buildingbridges$getMoveMode() == CockroachMoveMode.FLY) {
            // Preempted or gave up mid-air — gravity takes over ("land by falling"); AM's cockroach
            // is fall-immune either way.
            ((CockroachMovementState) this.roach).buildingbridges$forceWalk();
        }
        CockroachAltLocomotion.finishAltWander(this.roach);
        this.plan = null;
        this.phase = Phase.DONE;
    }

    @Override
    public void tick() {
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();
        this.roach.getNavigation().stop();
        this.ticksInPhase++;
        this.totalFlightTicks++;
        switch (this.phase) {
            case TAKEOFF -> tickTakeoff();
            case CRUISE -> tickCruise();
            case LAND -> tickLand();
            case DONE -> { /* nothing left to drive */ }
        }
    }

    private void tickTakeoff() {
        double vy = this.ticksInPhase == 1 ? TAKEOFF_LIFT_VY : TAKEOFF_HOLD_VY;
        Vec3 motion = this.roach.getDeltaMovement();
        this.roach.setDeltaMovement(motion.x, vy, motion.z);
        if (this.ticksInPhase >= TAKEOFF_TICKS) {
            beginCruise();
        }
    }

    private void beginCruise() {
        this.phase = Phase.CRUISE;
        this.ticksInPhase = 0;
    }

    private void tickCruise() {
        Path flyPath = this.plan.flyPath();
        if (!flyPath.isDone()) {
            BlockPos node = flyPath.getNextNodePos();
            Vec3 nodeTarget = new Vec3(node.getX() + 0.5D, node.getY() + NODE_STEER_Y_OFFSET, node.getZ() + 0.5D);
            double horizontalDistSqr = squareHorizontal(nodeTarget);
            if (horizontalDistSqr <= CRUISE_NODE_ARRIVAL_HORIZONTAL * CRUISE_NODE_ARRIVAL_HORIZONTAL
                    && Math.abs(this.roach.getY() - nodeTarget.y) <= CRUISE_NODE_ARRIVAL_VERTICAL) {
                flyPath.advance();
            }
        }
        if (flyPath.isDone()) {
            beginLand();
            return;
        }

        BlockPos node = flyPath.getNextNodePos();
        this.flightController.setWantedPosition(
                node.getX() + 0.5D, node.getY() + NODE_STEER_Y_OFFSET, node.getZ() + 0.5D, CRUISE_SPEED_MODIFIER);
        this.flightController.tick();
        CockroachAltLocomotion.clampSpeed(this.roach);

        BlockPos landingCell = this.plan.landingCell();
        double remaining = this.roach.position().distanceTo(
                new Vec3(landingCell.getX() + 0.5D, landingCell.getY() + LAND_TARGET_Y_OFFSET, landingCell.getZ() + 0.5D));
        if (remaining < this.bestRemainingDist - STUCK_MIN_IMPROVEMENT) {
            this.bestRemainingDist = remaining;
            this.lastImproveTick = this.totalFlightTicks;
        } else if (this.totalFlightTicks - this.lastImproveTick >= STUCK_TIMEOUT_TICKS) {
            abort();
            return;
        }

        if (this.totalFlightTicks >= CockroachConfig.FLIGHT_MAX_TICKS.get()) {
            double aboveTarget = this.roach.getY() - landingCell.getY();
            if (aboveTarget <= MAX_TICKS_LAND_THRESHOLD) {
                beginLand();
            } else {
                abort();
            }
        }
    }

    private void beginLand() {
        this.phase = Phase.LAND;
        this.ticksInPhase = 0;
        this.landBestRemainingDist = Double.MAX_VALUE;
        this.landLastImproveTick = 0;
    }

    private void tickLand() {
        BlockPos landingCell = this.plan.landingCell();
        Vec3 target = new Vec3(
                landingCell.getX() + 0.5D, landingCell.getY() + LAND_TARGET_Y_OFFSET, landingCell.getZ() + 0.5D);
        this.flightController.setWantedPosition(target.x, target.y, target.z, LAND_SPEED_MODIFIER);
        this.flightController.tick();
        clampLandSpeed();

        double remaining = this.roach.position().distanceTo(target);
        if (this.roach.onGround() || remaining < LAND_ARRIVAL_DIST) {
            ((CockroachMovementState) this.roach).buildingbridges$setMoveMode(CockroachMoveMode.WALK, Direction.DOWN);
            this.phase = Phase.DONE;
            return;
        }

        if (remaining < this.landBestRemainingDist - LAND_STUCK_MIN_IMPROVEMENT) {
            this.landBestRemainingDist = remaining;
            this.landLastImproveTick = this.ticksInPhase;
        } else if (this.ticksInPhase - this.landLastImproveTick >= LAND_STUCK_TIMEOUT_TICKS) {
            abort();
            return;
        }
        if (this.ticksInPhase >= LAND_MAX_TICKS) {
            abort();
        }
    }

    /** {@code LAND}'s own halved cap ("with the cap halved again") — half of
     *  {@link CockroachAltLocomotion#altBlocksPerTick}, not the shared full cap every other alt
     *  goal uses. */
    private void clampLandSpeed() {
        Vec3 motion = this.roach.getDeltaMovement();
        double max = CockroachAltLocomotion.altBlocksPerTick(this.roach) * LAND_SPEED_CAP_SCALE;
        double lengthSqr = motion.lengthSqr();
        if (lengthSqr > 0.0D && lengthSqr > max * max) {
            this.roach.setDeltaMovement(motion.scale(max / Math.sqrt(lengthSqr)));
        }
    }

    /** {@code forceWalk()} — gravity takes over mid-air; the roach falls but AM's cockroach is
     *  fall-immune, so this is always safe (plan). */
    private void abort() {
        ((CockroachMovementState) this.roach).buildingbridges$forceWalk();
        this.phase = Phase.DONE;
    }

    private double squareHorizontal(Vec3 target) {
        double dx = target.x - this.roach.getX();
        double dz = target.z - this.roach.getZ();
        return dx * dx + dz * dz;
    }

    private enum Phase {
        TAKEOFF,
        CRUISE,
        LAND,
        DONE
    }
}
