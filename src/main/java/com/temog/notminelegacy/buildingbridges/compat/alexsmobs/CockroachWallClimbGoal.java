package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;

/**
 * Feature 5 (wall climb) — plan §1/§4.4, extended by the 2026-09-27 fix pass (FIX-PLAN §1.3) with a
 * wall-perch phase pair (PERCH/DESCEND) alongside the original mantle-only path, and by the Sol
 * (GPT-5.6) climb-design consult's concrete corrections (numbered below as "Sol #n",
 * {@code SOL-CLIMB-CONSULT.md}). Priority 6 (inserted after the flight goal — H1), the same
 * idle-wander tier {@link CockroachFlightWanderGoal} occupies: a roach that is fleeing, hurt, held,
 * burrowing/camping, pursuing a BB shelter/ootheca site, or already running any other non-idle goal
 * never gets past {@link CockroachAltLocomotion#canStartAltWander}.
 *
 * <p>The roach's REAL navigator ({@code CockroachGapNavigation}) and {@code MoveControl} are never
 * swapped (plan D8, shared with flight) — {@code APPROACH} drives them normally (a real ground path,
 * then a plain {@code MoveControl} nudge once the path runs out, the
 * {@code BetterWallClimberNavigation} "keep steering after the path ends" idea, borrowed rather than
 * subclassed since this goal only ever needs it for the last stretch into a wall). Every later phase
 * stops the ground nav and puppets {@code deltaMovement}/yaw by hand instead, the same "suspend nav,
 * puppet by hand" idiom the spider hold and {@link CockroachFlightWanderGoal} both use.
 *
 * <h3>Phases</h3>
 * <ol>
 *   <li>{@code APPROACH} (mode stays {@code WALK}) — walk to the wall's base cell.</li>
 *   <li>{@code ATTACH} (exactly 1 tick) — snap flat against the wall, face it, switch to
 *       {@code CLIMB}.</li>
 *   <li>{@code ASCEND} — vertical climb at the shared alt-locomotion speed, belly to the wall,
 *       correcting sideways drift; drops on losing the wall, getting stuck, or timing out.</li>
 *   <li>{@code MANTLE} (≤ {@value #MANTLE_MAX_TICKS} ticks, {@code ClimbKind.MANTLE} plans only) —
 *       push up and over the lip; once clear of the wall plane, hand off to {@code WALK} and let
 *       gravity set the roach down on top.</li>
 *   <li>{@code PERCH} ({@code ClimbKind.PERCH} plans only) — cling flat on the wall at a random
 *       height for a while, with small idle shuffles, then move on to {@code DESCEND}.</li>
 *   <li>{@code DESCEND} ({@code ClimbKind.PERCH} plans only) — climb back down at alt speed, belly
 *       still to the wall, then hand off to {@code WALK} a short hop above the floor and let gravity
 *       finish it.</li>
 * </ol>
 * Any veto drops out via {@link #abort()} ({@code forceWalk()}: gravity takes over — AM's cockroach
 * is fall-immune, so this is always safe). A mantle only ever climbs up (plan D10); a perch also
 * climbs back down under its own steam via {@code DESCEND} (FD1 — this supersedes D10's "climb up
 * only" for perches specifically).
 *
 * <p>The client-side belly-to-wall render pose is entirely
 * {@code CockroachWallClimbRenderMixin}'s job, driven purely off the synced move-mode byte and climb
 * face — this goal never touches the model.
 */
public class CockroachWallClimbGoal extends Goal {

    /** {@code MoveControl}'s own speed modifier for both the initial ground path and the
     *  path's-end steering nudge. */
    private static final double APPROACH_SPEED_MODIFIER = 1.0D;
    /** Once the ground path is done, {@code MoveControl} keeps steering toward the base cell's
     *  centre while horizontal distance exceeds this (plan §4.4). */
    private static final double APPROACH_STEER_HORIZONTAL_THRESHOLD = 0.3D;
    /** {@code APPROACH} → {@code ATTACH} once horizontal distance to the base cell's centre is at
     *  most this AND the roach is grounded (and {@link CockroachWallClimbPathing#revalidate}
     *  agrees the spot is still good — Sol #4/#5). */
    private static final double ATTACH_HORIZONTAL_THRESHOLD = 0.35D;
    /** {@code APPROACH} gives up (ends the goal outright, mode never left {@code WALK} so no drop
     *  is needed) after this many ticks without reaching the base cell. Sol #4/#5's revalidation
     *  failures (an occupied base cell, a wall that changed underfoot) are absorbed by this same
     *  timeout rather than any special-cased wait — "wait only within the existing 100-tick
     *  timeout; do not snap through it". */
    private static final int APPROACH_TIMEOUT_TICKS = 100;

    /** {@code ATTACH}'s one-shot snap: the wall-normal coordinate lands this far behind the wall
     *  plane (plan §4.4 "wallPlane - halfW - 0.01"); also the wall re-press's {@code d0} offset
     *  (plan §1.3 "Wall re-press"). */
    private static final double ATTACH_WALL_NORMAL_MARGIN = 0.01D;
    /** {@code ATTACH}'s one-shot snap: the lateral (along-the-wall) coordinate moves toward the
     *  base cell's centre by at most this much (plan §4.4 "≤ 0.05 per tick"). */
    private static final double ATTACH_LATERAL_STEP_MAX = 0.05D;

    /** The wall re-press's baseline push into the wall, every tick of {@code ASCEND}/{@code PERCH}/
     *  {@code DESCEND} (plan §1.3 "Wall re-press": {@code WALL_PRESS_BASE}). */
    private static final double WALL_PRESS_BASE = 0.02D;
    /** The wall re-press's extra push once an entity shove has carried the roach further than
     *  {@link #ATTACH_WALL_NORMAL_MARGIN}'s snap distance off the wall, clamped at this much on top
     *  of {@link #WALL_PRESS_BASE} (plan §1.3: "recovers from entity pushes within a tick or two"). */
    private static final double WALL_PRESS_MAX = 0.08D;

    /** {@code ASCEND}/{@code DESCEND}'s lateral-error correction gain toward the base cell's centre
     *  ("clamp(0.2*err, ±0.03)", plan §4.4), shared by both directions since it's the same
     *  "stay over the base column" rule either way. */
    private static final double WALL_LATERAL_CORRECTION_GAIN = 0.2D;
    private static final double WALL_LATERAL_CORRECTION_MAX = 0.03D;
    /** {@code ASCEND} → {@code MANTLE} once the roach's feet are within this far below the top
     *  cell's Y. Must exceed {@link CockroachWallClimbPathing}'s 0.15 {@code stillAttached} probe
     *  offset (a smaller margin left a window just under the top where the probe already reads the
     *  air above the wall and aborted the climb); MANTLE's upward push plus step-up covers the
     *  rest. */
    private static final double ASCEND_MANTLE_ARRIVAL_MARGIN = 0.2D;
    /** {@code ASCEND} → {@code PERCH} once the roach's feet are within this far below the plan's
     *  perch feet Y (plan §1.3 "ASCEND": "y >= perchY - 0.02"). */
    private static final double PERCH_ARRIVAL_EPSILON = 0.02D;
    /** {@code ASCEND}/{@code DESCEND}'s stuck check: height gained (ASCEND) or lost (DESCEND) must
     *  exceed this... */
    private static final double VERTICAL_STUCK_MIN_GAIN = 0.05D;
    /** ...within this many ticks, or the climb drops (plan §4.4/§1.3 "stuck: <0.05 over 20
     *  ticks"). */
    private static final int VERTICAL_STUCK_TIMEOUT_TICKS = 20;

    /** {@code PERCH}'s shuffle gap: the ticks between one idle shuffle and the next roll for the
     *  next one (plan §1.3 "PERCH": "every 30-90 ticks"). {@code PERCH}'s own idle duration has no
     *  dedicated constant here — it's rolled straight from
     *  {@link CockroachConfig#CLIMB_PERCH_MIN_TICKS}/{@link CockroachConfig#CLIMB_PERCH_MAX_TICKS}
     *  in {@link #beginPerch()}, clamped with {@code max(min, max)} against a misconfigured TOML
     *  (config table note, plan §1.4). */
    private static final int PERCH_SHUFFLE_MIN_GAP = 30;
    private static final int PERCH_SHUFFLE_MAX_GAP = 90;
    /** {@code PERCH}'s shuffle target offsets from the current spot, lateral (stays inside the same
     *  block column) and vertical (clamped to the plan's perch range) — plan §1.3 "PERCH". */
    private static final double PERCH_SHUFFLE_LATERAL = 0.25D;
    private static final double PERCH_SHUFFLE_VERTICAL = 0.25D;
    /** {@code PERCH}'s shuffle steering speed cap, as a fraction of the shared alt-locomotion speed
     *  (plan §1.3 "PERCH": "capped at 0.5 * altBlocksPerTick"). */
    private static final double PERCH_SHUFFLE_SPEED_SCALE = 0.5D;

    /** {@code DESCEND} hands off to {@code WALK} this far above the base cell's real standable
     *  surface ({@link CockroachWallClimbPathing.ClimbPlan#baseFeetY()}, Sol #3 — not
     *  {@code base.getY()}), so gravity drops the last stretch while the render blends out instead
     *  of the tail (which renders below the feet at full climb blend) clipping the floor (plan §1.3
     *  "DESCEND", FD5). */
    private static final double DESCEND_HANDOFF_HEIGHT = 0.3D;
    /** {@code DESCEND}'s primary, geometric hand-off condition. */
    private static final double DESCEND_ARRIVAL_EPSILON = 0.01D;
    /** {@code DESCEND}'s secondary hand-off condition: Sol #9 — {@code onGround()} is reliable only
     *  after a genuine downward collision, which can be a tick stale relative to this tick's own
     *  velocity, so it's only trusted this close to the geometric hand-off height, never on its
     *  own. */
    private static final double DESCEND_ONGROUND_TOLERANCE = 0.1D;

    /** {@code MANTLE}'s push up and over the lip (plan §4.4). */
    private static final double MANTLE_HORIZONTAL_PUSH = 0.12D;
    private static final double MANTLE_VERTICAL_PUSH = 0.08D;
    /** {@code MANTLE} hands off to {@code WALK} once the roach's centre clears the wall plane by at
     *  least half its own width plus this margin (plan §4.4 "halfW + 0.05"). */
    private static final double MANTLE_PAST_WALL_MARGIN = 0.05D;
    /** {@code MANTLE} gives up (drops) if it never clears the lip within this many ticks. */
    private static final int MANTLE_MAX_TICKS = 12;

    private final EntityCockroach roach;

    /** Own roll gate, same shape as {@link CockroachFlightWanderGoal#canUse()}'s. */
    private long nextRollGameTime = Long.MIN_VALUE;

    private CockroachWallClimbPathing.ClimbPlan plan;
    private Phase phase = Phase.DONE;
    private int ticksInPhase;
    /** {@code ASCEND}'s own stuck tracker (mirrors {@code CockroachFlightWanderGoal}'s CRUISE
     *  stuck check, scoped to this phase only). Tracks the highest Y reached. */
    private double bestClimbY;
    private int lastClimbGainTick;
    /** {@code DESCEND}'s own stuck tracker — the mirror image of {@link #bestClimbY}/
     *  {@link #lastClimbGainTick}: tracks the lowest Y reached. */
    private double lowestDescendY;
    private int lastDescendGainTick;

    /** {@code PERCH}'s countdown to {@code DESCEND} (plan §1.3 "PERCH": "randomBetween(60, 200)",
     *  TEST/endgame per {@link CockroachConfig#CLIMB_PERCH_MIN_TICKS}/
     *  {@link CockroachConfig#CLIMB_PERCH_MAX_TICKS}). */
    private int perchTicksLeft;
    /** {@code PERCH}'s next shuffle, as an absolute {@link #ticksInPhase} value. */
    private int nextShuffleAtTick;
    /** {@code PERCH}'s current shuffle target — with no pending shuffle this just holds the spot
     *  {@code PERCH} was entered at, so the only velocity is the wall re-press (plan §1.3
     *  "PERCH"). */
    private double shuffleTargetLateral;
    private double shuffleTargetFeetY;

    public CockroachWallClimbGoal(EntityCockroach roach) {
        this.roach = roach;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (!CockroachConfig.CLIMB_ENABLED.get()) {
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
        if (this.roach.getRandom().nextDouble() >= CockroachConfig.CLIMB_CHANCE.get()) {
            return false;
        }
        // find() covers the light rule's destination half — the base cell and the mantle-top/perch
        // position it returns are each already strictly below ALT_START_MAX_LIGHT_EXCLUSIVE.
        this.plan = CockroachWallClimbPathing.find(this.roach);
        return this.plan != null;
    }

    /**
     * ATTACH's one-shot snap, ASCEND/PERCH/DESCEND's per-tick velocity/yaw pinning and MANTLE's push
     * all need to run every real tick, not every other one — the same every-tick-driving shape
     * {@code AMRhinocerosSleepGoal#requiresUpdateEveryTick()} and
     * {@link CockroachFlightWanderGoal#requiresUpdateEveryTick()} document needing this override
     * for. Without it, {@code Mob#serverAiStep}'s {@code (server tick + id) % 2} stagger only calls
     * {@link #tick()} — and so every phase's own steering, not just the {@code markAltDriven()}
     * heartbeat (which would stay safely under the state mixin's 5-tick orphan guard either way) —
     * on every other game tick, halving the effective climb/mantle speed and doubling every
     * tick-counted duration (the timeouts above) in practice.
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
        if (this.phase == Phase.DONE) {
            return false;
        }
        if (this.phase == Phase.APPROACH) {
            // Plan §4.4: "the §1 veto set minus onGround/isDone" — APPROACH is still plain
            // WALK-mode ground travel, so re-checking onGround()/ground-nav-isDone() here would
            // just fight the path it's actively following. canContinueApproach() carries its own
            // user-light-rule release check (own position + plan.base()).
            return canContinueApproach();
        }
        // shouldContinueAlt carries the user light rule's release half for ASCEND/MANTLE/PERCH/
        // DESCEND — a roach whose own position brightens past the release threshold on the wall
        // returns false here, and stop() below drops it off the wall exactly like a flee/hurt abort.
        return CockroachAltLocomotion.shouldContinueAlt(this.roach, CockroachMoveMode.CLIMB);
    }

    private boolean canContinueApproach() {
        if (!(this.roach.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        CockroachMovementState state = (CockroachMovementState) this.roach;
        if (state.buildingbridges$getMoveMode() != CockroachMoveMode.WALK) {
            return false;
        }
        if (this.roach.isInWater() || this.roach.isInLava() || this.roach.isPassenger() || this.roach.isVehicle()
                || this.roach.isInLove() || this.roach.isDancing()) {
            return false;
        }
        if (((CockroachHeldState) this.roach).buildingbridges$isHeldBySpider()
                || ((CockroachBurrowState) this.roach).buildingbridges$isBurrowing()) {
            return false;
        }
        if (((CockroachShelterActivityState) this.roach).buildingbridges$isPursuingBbShelterOrSite()) {
            return false;
        }
        if (state.buildingbridges$isFleeingOrHurt() || state.buildingbridges$hasNonIdleRunningGoal()) {
            return false;
        }
        // 2026-09-27 user light rule: APPROACH is still plain WALK travel toward plan.base() — end
        // the goal (mode never left WALK, so no forceWalk() drop is needed) the instant either the
        // roach's own cell or its immediate destination (the base cell it is walking to) brightens
        // past the release threshold. The eventual mantle-top/perch destination is covered once
        // APPROACH tries to hand off to ATTACH, via CockroachWallClimbPathing#revalidate's own
        // light re-check; the airborne/on-wall phases beyond that are covered by
        // CockroachAltLocomotion#shouldContinueAlt's own-position check.
        if (CockroachAltLocomotion.isTooBrightToContinue(this.roach.level(), this.roach.blockPosition())
                || CockroachAltLocomotion.isTooBrightToContinue(this.roach.level(), this.plan.base())) {
            return false;
        }
        // FD3 (FIX-PLAN §1.4): the old hard-coded isSwarming()/isExiled() veto is replaced by the
        // configurable population cap shared with flight's own canStartAltWander check.
        return !CockroachAltLocomotion.isAltWanderPopulationVetoed(serverLevel);
    }

    @Override
    public void start() {
        this.phase = Phase.APPROACH;
        this.ticksInPhase = 0;
        // Sol #4: reserved for this goal's whole lifetime (released in stop()), so no other roach's
        // find()/revalidate() can pick the same column while this one is still on it — even mid
        // APPROACH, before either roach has actually attached.
        CockroachWallClimbPathing.reserveColumn((ServerLevel) this.roach.level(), this.plan.base(), this.plan.face());
        if (this.plan.approachPath() != null) {
            this.roach.getNavigation().moveTo(this.plan.approachPath(), APPROACH_SPEED_MODIFIER);
        }
    }

    @Override
    public void stop() {
        if (((CockroachMovementState) this.roach).buildingbridges$getMoveMode() == CockroachMoveMode.CLIMB) {
            // Preempted or gave up mid-climb — gravity takes over ("land by falling"); AM's
            // cockroach is fall-immune either way.
            ((CockroachMovementState) this.roach).buildingbridges$forceWalk();
        }
        if (this.plan != null) {
            CockroachWallClimbPathing.releaseColumn((ServerLevel) this.roach.level(), this.plan.base(), this.plan.face());
        }
        CockroachAltLocomotion.finishAltWander(this.roach);
        this.roach.getNavigation().stop();
        this.plan = null;
        this.phase = Phase.DONE;
    }

    @Override
    public void tick() {
        this.ticksInPhase++;
        switch (this.phase) {
            case APPROACH -> tickApproach();
            case ATTACH -> tickAttach();
            case ASCEND -> tickAscend();
            case MANTLE -> tickMantle();
            case PERCH -> tickPerch();
            case DESCEND -> tickDescend();
            case DONE -> { /* nothing left to drive */ }
        }
    }

    private void tickApproach() {
        double horizontal = horizontalDistanceToBaseCentre();
        if (this.roach.getNavigation().isDone() && horizontal > APPROACH_STEER_HORIZONTAL_THRESHOLD
                && isBaseCellClear()) {
            // The ground path ended short of the base cell (or there never was one) — keep closing
            // the gap by hand, the BetterWallClimberNavigation idea (plan §4.4). Sol #5: skip the
            // nudge (simply wait) rather than steering into a base cell another roach is standing
            // in.
            BlockPos base = this.plan.base();
            this.roach.getMoveControl().setWantedPosition(
                    base.getX() + 0.5D, base.getY(), base.getZ() + 0.5D, APPROACH_SPEED_MODIFIER);
        }
        if (horizontal <= ATTACH_HORIZONTAL_THRESHOLD && this.roach.onGround()
                && CockroachWallClimbPathing.revalidate(this.roach, this.plan, attachBoundingBox())) {
            // Sol #4/#5: re-checked right here, not trusted from whenever find() first ran —
            // geometry, sun exposure, perch-band and occupancy all re-verified, plus the attach spot
            // itself is collision-free.
            beginAttach();
            return;
        }
        if (this.ticksInPhase >= APPROACH_TIMEOUT_TICKS) {
            // No drop needed: mode never left WALK during APPROACH.
            this.phase = Phase.DONE;
        }
    }

    private double horizontalDistanceToBaseCentre() {
        BlockPos base = this.plan.base();
        double dx = this.roach.getX() - (base.getX() + 0.5D);
        double dz = this.roach.getZ() - (base.getZ() + 0.5D);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Sol #5's "before the final nudge" check: is the base cell itself currently collision-free
     *  for this roach (i.e. not already stood in by another roach it would otherwise get shoved
     *  through)? */
    private boolean isBaseCellClear() {
        return this.roach.level().noCollision(this.roach, new AABB(this.plan.base()));
    }

    /** The bounding box the roach would occupy immediately after {@link #snapToWall} — Sol #5's
     *  "the planned attachment approach" box, re-checked by
     *  {@link CockroachWallClimbPathing#revalidate}. */
    private AABB attachBoundingBox() {
        Direction face = this.plan.face();
        boolean alongX = face.getAxis() == Direction.Axis.X;
        double halfWidth = this.roach.getBbWidth() / 2.0D;
        double normalStep = alongX ? face.getStepX() : face.getStepZ();
        double normalCoord = wallPlaneCoordinate(face) - normalStep * (halfWidth + ATTACH_WALL_NORMAL_MARGIN);
        double lateralTarget = lateralBaseCentre(face);
        double x = alongX ? normalCoord : lateralTarget;
        double z = alongX ? lateralTarget : normalCoord;
        double y = this.plan.baseFeetY();
        double height = this.roach.getBbHeight();
        return new AABB(x - halfWidth, y, z - halfWidth, x + halfWidth, y + height, z + halfWidth);
    }

    private void beginAttach() {
        this.phase = Phase.ATTACH;
        this.ticksInPhase = 0;
    }

    /** Exactly one tick (plan §4.4): snaps flat against the wall, faces it, switches to
     *  {@code CLIMB}, then falls straight through to {@link #beginAscend()} — {@code ATTACH}'s
     *  entire job is this one-shot setup, so there is nothing left to wait on. */
    private void tickAttach() {
        this.roach.getNavigation().stop();
        Direction face = this.plan.face();
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();
        ((CockroachMovementState) this.roach).buildingbridges$setMoveMode(CockroachMoveMode.CLIMB, face);
        pinClimbYaw(face);
        snapToWall(face);
        beginAscend();
    }

    private void beginAscend() {
        this.phase = Phase.ASCEND;
        this.ticksInPhase = 0;
        this.bestClimbY = this.roach.getY();
        this.lastClimbGainTick = 0;
    }

    private void tickAscend() {
        this.roach.getNavigation().stop();
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();
        Direction face = this.plan.face();
        boolean isPerch = this.plan.kind() == CockroachWallClimbPathing.ClimbKind.PERCH;

        // Sol #8: the arrival check runs BEFORE this tick's velocity is chosen, so an already-
        // arrived (or slightly overshot) roach never gets an extra downward-creeping tick out of
        // vy = min(alt, perchFeetY - y) going negative.
        if (isPerch) {
            if (this.roach.getY() >= this.plan.perchFeetY() - PERCH_ARRIVAL_EPSILON) {
                beginPerch();
                return;
            }
        } else if (this.roach.getY() >= this.plan.top().getY() - ASCEND_MANTLE_ARRIVAL_MARGIN) {
            beginMantle();
            return;
        }

        double vy;
        if (isPerch) {
            double remaining = this.plan.perchFeetY() - this.roach.getY();
            vy = Math.max(0.0D, Math.min(CockroachAltLocomotion.altBlocksPerTick(this.roach), remaining));
        } else {
            vy = CockroachAltLocomotion.altBlocksPerTick(this.roach);
        }
        double lateralCorrection = Mth.clamp(
                WALL_LATERAL_CORRECTION_GAIN * lateralOffsetFromBaseCentre(face),
                -WALL_LATERAL_CORRECTION_MAX, WALL_LATERAL_CORRECTION_MAX);
        applyWallPress(face, vy, lateralCorrection);
        pinClimbYaw(face);

        if (!CockroachWallClimbPathing.stillAttached(this.roach, face)) {
            abort();
            return;
        }
        if (this.roach.getY() > this.bestClimbY + VERTICAL_STUCK_MIN_GAIN) {
            this.bestClimbY = this.roach.getY();
            this.lastClimbGainTick = this.ticksInPhase;
        } else if (this.ticksInPhase - this.lastClimbGainTick >= VERTICAL_STUCK_TIMEOUT_TICKS) {
            abort();
            return;
        }
        if (this.ticksInPhase >= CockroachConfig.CLIMB_MAX_TICKS.get()) {
            abort();
        }
    }

    private void beginMantle() {
        this.phase = Phase.MANTLE;
        this.ticksInPhase = 0;
    }

    private void tickMantle() {
        this.roach.getNavigation().stop();
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();

        Direction face = this.plan.face();
        double dx = face.getStepX() * MANTLE_HORIZONTAL_PUSH;
        double dz = face.getStepZ() * MANTLE_HORIZONTAL_PUSH;
        // Sol #10: revalidate clearance before pushing, rather than repeatedly colliding with an
        // obstruction (a roach that crowded onto the ledge, a block placed mid-climb) until the
        // 12-tick timeout drops the climb anyway.
        AABB nextBox = this.roach.getBoundingBox().move(dx, MANTLE_VERTICAL_PUSH, dz);
        if (!this.roach.level().noCollision(this.roach, nextBox)) {
            abort();
            return;
        }
        this.roach.setDeltaMovement(dx, MANTLE_VERTICAL_PUSH, dz);
        pinClimbYaw(face);

        if (isPastWallPlane(face)) {
            ((CockroachMovementState) this.roach).buildingbridges$setMoveMode(CockroachMoveMode.WALK, Direction.DOWN);
            this.phase = Phase.DONE;
            return;
        }
        if (this.ticksInPhase >= MANTLE_MAX_TICKS) {
            abort();
        }
    }

    private void beginPerch() {
        this.phase = Phase.PERCH;
        this.ticksInPhase = 0;
        int minTicks = CockroachConfig.CLIMB_PERCH_MIN_TICKS.get();
        int maxTicks = Math.max(minTicks, CockroachConfig.CLIMB_PERCH_MAX_TICKS.get());
        this.perchTicksLeft = Mth.nextInt(this.roach.getRandom(), minTicks, maxTicks);
        // No pending shuffle yet — hold exactly where ASCEND left off (plan §1.3 "PERCH").
        this.shuffleTargetLateral = lateralBaseCentre(this.plan.face());
        this.shuffleTargetFeetY = this.plan.perchFeetY();
        this.nextShuffleAtTick = Mth.nextInt(this.roach.getRandom(), PERCH_SHUFFLE_MIN_GAP, PERCH_SHUFFLE_MAX_GAP);
    }

    private void tickPerch() {
        this.roach.getNavigation().stop();
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();
        Direction face = this.plan.face();

        if (this.ticksInPhase >= this.nextShuffleAtTick) {
            pickShuffleTarget();
            this.nextShuffleAtTick = this.ticksInPhase
                    + Mth.nextInt(this.roach.getRandom(), PERCH_SHUFFLE_MIN_GAP, PERCH_SHUFFLE_MAX_GAP);
        }

        double maxShuffleSpeed = PERCH_SHUFFLE_SPEED_SCALE * CockroachAltLocomotion.altBlocksPerTick(this.roach);
        double lateralCurrent = face.getAxis() == Direction.Axis.X ? this.roach.getZ() : this.roach.getX();
        double lateralCorrection = Mth.clamp(
                this.shuffleTargetLateral - lateralCurrent, -maxShuffleSpeed, maxShuffleSpeed);
        double vy = Mth.clamp(this.shuffleTargetFeetY - this.roach.getY(), -maxShuffleSpeed, maxShuffleSpeed);
        applyWallPress(face, vy, lateralCorrection);
        pinClimbYaw(face);

        if (!CockroachWallClimbPathing.stillAttached(this.roach, face)) {
            abort();
            return;
        }
        if (CockroachAltLocomotion.isSunExposed(this.roach.level(), this.roach.blockPosition())) {
            // Plan §1.3 "PERCH": climb down; do not drop.
            beginDescend();
            return;
        }
        if (--this.perchTicksLeft <= 0) {
            beginDescend();
        }
    }

    private void pickShuffleTarget() {
        double jitter = (this.roach.getRandom().nextDouble() * 2.0D - 1.0D);
        this.shuffleTargetLateral = lateralBaseCentre(this.plan.face()) + jitter * PERCH_SHUFFLE_LATERAL;
        double verticalJitter = (this.roach.getRandom().nextDouble() * 2.0D - 1.0D) * PERCH_SHUFFLE_VERTICAL;
        this.shuffleTargetFeetY = Mth.clamp(
                this.roach.getY() + verticalJitter, this.plan.perchMinFeetY(), this.plan.perchMaxFeetY());
    }

    private void beginDescend() {
        this.phase = Phase.DESCEND;
        this.ticksInPhase = 0;
        this.lowestDescendY = this.roach.getY();
        this.lastDescendGainTick = 0;
    }

    private void tickDescend() {
        this.roach.getNavigation().stop();
        ((CockroachMovementState) this.roach).buildingbridges$markAltDriven();
        Direction face = this.plan.face();

        double handoffY = this.plan.baseFeetY() + DESCEND_HANDOFF_HEIGHT;
        double y = this.roach.getY();
        boolean geometricArrival = y <= handoffY + DESCEND_ARRIVAL_EPSILON;
        boolean groundArrival = this.roach.onGround() && y <= handoffY + DESCEND_ONGROUND_TOLERANCE;
        if (geometricArrival || groundArrival) {
            // Sol #9: zero the wall-normal/lateral velocity before the hand-off, so the last
            // partial tick's press/correction doesn't leave the roach with sideways drift the
            // instant gravity (setMoveMode(WALK, DOWN), no push-off) takes over.
            this.roach.setDeltaMovement(0.0D, Math.min(this.roach.getDeltaMovement().y, 0.0D), 0.0D);
            ((CockroachMovementState) this.roach).buildingbridges$setMoveMode(CockroachMoveMode.WALK, Direction.DOWN);
            this.phase = Phase.DONE;
            return;
        }

        double vy = -Math.min(CockroachAltLocomotion.altBlocksPerTick(this.roach), y - handoffY);
        double lateralCorrection = Mth.clamp(
                WALL_LATERAL_CORRECTION_GAIN * lateralOffsetFromBaseCentre(face),
                -WALL_LATERAL_CORRECTION_MAX, WALL_LATERAL_CORRECTION_MAX);
        applyWallPress(face, vy, lateralCorrection);
        pinClimbYaw(face);

        if (!CockroachWallClimbPathing.stillAttached(this.roach, face)) {
            abort();
            return;
        }
        if (y < this.lowestDescendY - VERTICAL_STUCK_MIN_GAIN) {
            this.lowestDescendY = y;
            this.lastDescendGainTick = this.ticksInPhase;
        } else if (this.ticksInPhase - this.lastDescendGainTick >= VERTICAL_STUCK_TIMEOUT_TICKS) {
            abort();
            return;
        }
        if (this.ticksInPhase >= CockroachConfig.CLIMB_MAX_TICKS.get()) {
            abort();
        }
    }

    /** {@code forceWalk()} — gravity takes over; the roach falls but AM's cockroach is fall-immune,
     *  so this is always safe (plan). Named to match {@code CockroachFlightWanderGoal}'s identical
     *  abort idiom (plan's own "DROP" phase is this single action, not a multi-tick wait). */
    private void abort() {
        ((CockroachMovementState) this.roach).buildingbridges$forceWalk();
        this.phase = Phase.DONE;
    }

    private void pinClimbYaw(Direction face) {
        float yaw = face.toYRot();
        this.roach.setYRot(yaw);
        this.roach.setYBodyRot(yaw);
        this.roach.setYHeadRot(yaw);
    }

    /**
     * The shared wall re-press used by {@code ASCEND}, {@code PERCH} and {@code DESCEND} (plan
     * §1.3 "Wall re-press"): pushes back toward {@link #ATTACH_WALL_NORMAL_MARGIN}'s snap distance
     * behind the wall plane at a rate that grows with how far an entity push has shoved the roach
     * off it — recovering within a tick or two — instead of the old flat
     * {@code ASCEND_WALL_NORMAL_PUSH}. {@code lateralCorrection} (already computed by the caller —
     * ASCEND/DESCEND's "toward the base centre", PERCH's "toward the shuffle target") is added on
     * the perpendicular axis, and {@code vy} is passed straight through.
     */
    private void applyWallPress(Direction face, double vy, double lateralCorrection) {
        boolean alongX = face.getAxis() == Direction.Axis.X;
        double halfWidth = this.roach.getBbWidth() / 2.0D;
        double normalCoordCurrent = alongX ? this.roach.getX() : this.roach.getZ();
        double normalStep = alongX ? face.getStepX() : face.getStepZ();
        double d = normalStep * (wallPlaneCoordinate(face) - normalCoordCurrent);
        double d0 = halfWidth + ATTACH_WALL_NORMAL_MARGIN;
        double pressSpeed = WALL_PRESS_BASE + Mth.clamp(d - d0, 0.0D, WALL_PRESS_MAX);
        double vx = face.getStepX() * pressSpeed;
        double vz = face.getStepZ() * pressSpeed;
        if (alongX) {
            vz += lateralCorrection;
        } else {
            vx += lateralCorrection;
        }
        this.roach.setDeltaMovement(vx, vy, vz);
    }

    /** The wall plane's coordinate along {@code face}'s axis — the integer boundary between the
     *  base cell and the climbed wall cell, on whichever side {@code face} points to. */
    private double wallPlaneCoordinate(Direction face) {
        BlockPos base = this.plan.base();
        return face.getAxis() == Direction.Axis.X
                ? base.getX() + (face.getStepX() > 0 ? 1.0D : 0.0D)
                : base.getZ() + (face.getStepZ() > 0 ? 1.0D : 0.0D);
    }

    /** The base cell's own centre, along the lateral (along-the-wall) axis for {@code face} — the
     *  "stay over the base column" target every phase's lateral correction steers toward (ATTACH's
     *  snap, ASCEND/DESCEND's correction, PERCH's un-shuffled resting spot). */
    private double lateralBaseCentre(Direction face) {
        BlockPos base = this.plan.base();
        return face.getAxis() == Direction.Axis.X ? base.getZ() + 0.5D : base.getX() + 0.5D;
    }

    /** Plan §4.4 {@code ATTACH} snap: pins the wall-normal coordinate {@code halfWidth +
     *  ATTACH_WALL_NORMAL_MARGIN} behind the wall plane and nudges the lateral coordinate toward
     *  the base cell's centre by at most {@link #ATTACH_LATERAL_STEP_MAX}. */
    private void snapToWall(Direction face) {
        boolean alongX = face.getAxis() == Direction.Axis.X;
        double halfWidth = this.roach.getBbWidth() / 2.0D;
        double normalStep = alongX ? face.getStepX() : face.getStepZ();
        double normalCoord = wallPlaneCoordinate(face) - normalStep * (halfWidth + ATTACH_WALL_NORMAL_MARGIN);

        double lateralTarget = lateralBaseCentre(face);
        double lateralCurrent = alongX ? this.roach.getZ() : this.roach.getX();
        double lateralCoord = lateralCurrent
                + Mth.clamp(lateralTarget - lateralCurrent, -ATTACH_LATERAL_STEP_MAX, ATTACH_LATERAL_STEP_MAX);

        if (alongX) {
            this.roach.setPos(normalCoord, this.roach.getY(), lateralCoord);
        } else {
            this.roach.setPos(lateralCoord, this.roach.getY(), normalCoord);
        }
    }

    /** {@code ASCEND}/{@code DESCEND}'s lateral-error input for {@link #WALL_LATERAL_CORRECTION_GAIN}
     *  — the same "toward the base cell's centre" target {@link #snapToWall} pins on entry, re-read
     *  every tick since drift can accumulate over a long climb. */
    private double lateralOffsetFromBaseCentre(Direction face) {
        double target = lateralBaseCentre(face);
        double current = face.getAxis() == Direction.Axis.X ? this.roach.getZ() : this.roach.getX();
        return target - current;
    }

    /** {@code MANTLE}'s exit condition: the roach's centre has cleared the wall plane, in the
     *  direction of {@code face}, by at least half its own width plus {@link #MANTLE_PAST_WALL_MARGIN}. */
    private boolean isPastWallPlane(Direction face) {
        boolean alongX = face.getAxis() == Direction.Axis.X;
        double coord = alongX ? this.roach.getX() : this.roach.getZ();
        double step = alongX ? face.getStepX() : face.getStepZ();
        double signedPast = step * (coord - wallPlaneCoordinate(face));
        return signedPast >= this.roach.getBbWidth() / 2.0D + MANTLE_PAST_WALL_MARGIN;
    }

    private enum Phase {
        APPROACH,
        ATTACH,
        ASCEND,
        MANTLE,
        PERCH,
        DESCEND,
        DONE
    }
}
