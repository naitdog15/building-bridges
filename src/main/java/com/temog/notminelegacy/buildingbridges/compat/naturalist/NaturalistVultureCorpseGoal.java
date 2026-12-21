package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.mojang.logging.LogUtils;
import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.CorpseVultureAccessibility;
import com.temog.notminelegacy.buildingbridges.compat.VultureLandedCallScheduler;
import com.temog.notminelegacy.buildingbridges.compat.VultureLandingScatter;
import com.temog.notminelegacy.buildingbridges.compat.VulturePhase;
import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Owns Naturalist's complete vulture/corpse behaviour as one selector goal: acquire a critically
 * wounded player or existing corpse, circle, hand a dead player off to the newly-created corpse,
 * descend under a feeding lease, perch, feed, flush, and re-circle. Keeping all of those states in
 * one object is intentional. They share one target, one lease, one orbit counter, and one persistent
 * clear-area history; splitting them would recreate the selector-arbitration and stop/start state
 * loss that {@code AMFlyCorpseFleeGoal} had to fix during playtesting.
 *
 * <p><b>Native theft is still authoritative.</b> This goal is wired above Naturalist's native
 * {@code VultureAttackGoal}, so {@link #canUse()} and {@link #canContinueToUse()} both explicitly
 * yield whenever that goal's player-theft precondition is true: target health at most six, target
 * main hand non-empty, and this vulture's main hand empty. The corpse goal deliberately does not
 * copy the held-item clause into its own acquisition predicate; the agreed circling trigger is
 * health-only. Once theft finishes, the retained corpse/player engagement can resume without a
 * new wide scan, following {@code AMFlyCorpseAttractionGoal}'s lesson not to discard a still-valid
 * target merely because a higher-priority goal interrupted it.
 *
 * <p><b>The long approach cannot actually path 100 blocks, so it is a hybrid, not a plain
 * {@code navigation.moveTo}.</b> Naturalist's {@code Vulture.createAttributes()} never sets
 * {@code Attributes.FOLLOW_RANGE}, so it inherits {@code Mob}'s default of 16.0.
 * {@code PathNavigation.createPath} passes that value to {@code PathFinder.findPath} as the hard
 * cutoff beyond which no node's neighbours are ever expanded — a target 100 blocks away (the new
 * {@code corpseDetectRange} default, see {@code VultureConfig#CORPSE_DETECT_RANGE}) can therefore
 * never get a complete path, only a short partial one toward it. {@link #driveOrbit(Vec3)}
 * accordingly steers with raw {@code MoveControl.setWantedPosition} (see
 * {@link #steerLongApproach}) — the same mechanism the steady-state orbit already uses, what
 * Naturalist's own {@code HighAltitudeFlyingWanderGoal} uses, and what Alex's Mobs'
 * {@code DirectPathNavigator} degenerates into for the Soul Vulture — for as long as the target is
 * outside the vulture's own live, attribute-derived pathable range, then hands over to the real
 * {@code navigation.moveTo} (exactly as Naturalist's {@code VultureSearchForFoodGoal} and
 * {@code AMFlyCorpseAttractionGoal} use it) once genuinely within it, for a properly obstacle-aware
 * final approach. Both legs fly at {@link #LONG_APPROACH_SPEED}, not full speed — flying the whole
 * distance at full speed would read as a homing missile locking onto a corpse the instant it's
 * noticed, the opposite of the intended "linger, don't attract" image. The steady-state orbit uses
 * the likewise-unhurried {@link #ORBIT_MOVE_SPEED} for the same reason; only the final short hop
 * from orbit into perch range (see {@link #tickDescending()}) and the takeoff climb use the
 * brisker {@link #MOVE_SPEED}. Direct {@code setPos} plus zero velocity is reserved exclusively for
 * the landed pin, mirroring {@code AMFlyCorpseAttractionGoal.pinToLandedSpot}. Unlike that fly
 * goal, this goal does not ride a displaced corpse: it compares the corpse against the position
 * recorded when the lease was acquired and takes off after even a small real displacement.
 *
 * <p><b>Reservations are leases, not counters.</b> A slot is atomically reserved before descent,
 * re-reserved and checked again at landing, and released on every explicit exit: stop, invalid
 * corpse, lost lease, liquid contact, menu-open flush, player flush, descent timeout, or corpse
 * movement. {@link CorpseEntity#getFeedingSlotIndex(java.util.UUID)} produces a stable angular
 * perch offset, so concurrent feeders never pin to the same point. The corpse's own pruning
 * backstop remains responsible for death/removal/chunk-unload paths where Minecraft may omit
 * {@link #stop()} entirely.
 *
 * <p><b>Flush state survives selector interruption.</b> The cached threat, clear-area counter, and
 * {@link #waitingForClear} are deliberately not reset from {@link #stop()}. Resetting them there is
 * the exact {@code AMFlyCorpseFleeGoal} regression that produced an endless leave/return
 * oscillation. An open corpse menu uses the same flush path and blocks every effect, because the
 * corpse menu's normal inventory broadcast is slower than a feeding tick can safely assume.
 *
 * <p><b>Beak food (plan a/b) is the one deliberate exception to "this goal owns the entire
 * state machine."</b> {@link VulturePhase#EATING} is a short, visible-food sub-state entered from
 * {@link #tickFeeding()} whenever a completed cycle's carrion roll actually succeeds (see
 * {@link #beginBeakEating}) — the meat is placed in the beak via
 * {@code NaturalistVultureBeakFood#placeBeakFood} and held for
 * {@link VultureConfig#BEAK_FOOD_EAT_TICKS} before being swallowed. If the bird is interrupted
 * while genuinely in this sub-state, {@link #beginTakeoff} escalates the takeoff into a real
 * abandon instead of the normal flush-and-recircle — see that method's own comment — and the bird
 * leaves WITH its food. A separate, small {@code NaturalistVultureBeakFeedGoal} (plan c) then takes
 * over once native flight/wander AI resumes, bringing the bird down somewhere to finish the meal
 * before handing control back; see that class's own javadoc for why this one narrow slice is a
 * genuinely different goal rather than more branches bolted onto this one. This goal's own
 * {@link #canUse()} declines to start a FRESH engagement while the bird still carries that food
 * (see the {@code hasCarriedFood} check there), so the two goals can never fight over the bird —
 * but a bird already {@link VulturePhase#PERCHED}/{@link VulturePhase#FEEDING}/
 * {@link VulturePhase#EATING} on a corpse is a RETAINED engagement, not a fresh one, so that same
 * check is never reached for the legitimate on-corpse case.
 *
 * <p>Every behavioural tuning value exposed by the feature is read live from {@link VultureConfig}.
 * The small constants below are protocol/implementation cadence (scan throttles, animation lengths,
 * geometric arrival tolerances, and the short owner-independent death handoff window), not duplicate
 * gameplay configuration. In particular, the handoff is a delayed positional scan near the death
 * point and never examines owner profile: {@code PlayerDeathHandler} adds a corpse to the level
 * before assigning that profile.
 */
public class NaturalistVultureCorpseGoal extends Goal {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Idle selector scans are intentionally sparse and jittered so a flock does not scan in
     * lockstep. Widened from 20/10 alongside {@code VultureConfig#CORPSE_DETECT_RANGE}'s default
     * jumping from 32 to 100 blocks: {@link #findNearestCircleableCorpse} builds an AABB of the
     * configured range in every direction, so the horizontal chunk area a single sweep visits grew
     * roughly 16x (a 64-block-side box vs a 200-block-side box). {@code Level#getNearestPlayer}
     * (used for the player half of acquisition) stays cheap at any radius and needed no change —
     * only the corpse entity-class sweep is range-sensitive. Roughly halving the sweep frequency
     * offsets the heavier per-sweep cost; acquisition doesn't need to be instant, since neither a
     * dying player nor a corpse is going anywhere in the extra second or two.
     */
    private static final int ACQUIRE_SCAN_INTERVAL = 40;
    private static final int ACQUIRE_SCAN_JITTER = 20;
    /** Player proximity is cheap but still cached; {@code canUse()} can run for every vulture every tick. */
    private static final int PLAYER_SCAN_INTERVAL = 5;
    private static final int PATH_RECALC_INTERVAL = 20;
    /** Delay lets PlayerDeathHandler finish creating/configuring the corpse before positional lookup. */
    private static final int HANDOFF_INITIAL_DELAY = 3;
    private static final int HANDOFF_SCAN_WINDOW = 20;
    private static final int HANDOFF_SCAN_INTERVAL = 2;
    private static final double HANDOFF_SCAN_RADIUS = 4.0D;
    /** Naturalist's authored one-shot clips are 0.9 s for landing and 0.7 s for takeoff. */
    private static final int LAND_ANIMATION_TICKS = 18;
    private static final int TAKEOFF_ANIMATION_TICKS = 14;
    /** A smooth desired orbit; completed-circle credit is measured from actual bird position. */
    private static final double ORBIT_STEP_RADIANS = 0.06D;
    /** Final descent-to-perch hop and the takeoff climb — both short, so full speed reads fine. */
    private static final double MOVE_SPEED = 1.0D;
    /**
     * Speed modifier for BOTH legs of the long approach — the direct-steer far leg
     * ({@link #steerLongApproach}) and the real-pathfinding near leg — see this class's javadoc
     * for why the approach is a hybrid of the two at all. Deliberately well below
     * {@link #MOVE_SPEED}: a visibly unhurried drift toward a target noticed from far away, not a
     * beeline. Also governs the shorter re-approach hop when the bird has wandered too far from
     * its own orbit mid-circle, so a mid-orbit correction reads with the same lazy quality as the
     * initial approach rather than a sudden speed change.
     */
    private static final double LONG_APPROACH_SPEED = 0.55D;
    /**
     * Speed modifier for the steady-state circling motion driven by {@code MoveControl}. Also kept
     * below {@link #MOVE_SPEED} so the orbit itself reads as a lazy, ominous loiter once the bird
     * arrives, rather than a brisk patrol — "linger rather than attract" applies to the whole
     * engagement, not just the initial approach.
     */
    private static final double ORBIT_MOVE_SPEED = 0.7D;

    /**
     * Fraction of the vulture's live {@code Attributes.FOLLOW_RANGE} within which
     * {@code navigation.moveTo} can actually solve a path at all — see this class's javadoc for
     * the mechanism. Read live via {@link #pathableApproachRange()} rather than hardcoding 16:
     * another mod or a modpack could change the attribute, and an attribute-derived threshold
     * stays correct if it does. <b>Deliberately does NOT raise the attribute itself</b> —
     * {@code TargetGoal#getFollowDistance()} reads the same attribute, so widening it would also
     * widen Naturalist's native undead-targeting, low-health-player theft, and wounded-prey
     * ({@code NaturalistVulturePreyMixin}) goals, an out-of-scope change to native behaviour. Kept
     * comfortably below 1.0, not at the hard cutoff itself, so the handover happens with margin
     * before the point where {@code PathFinder} stops expanding nodes and returns only a token
     * partial path.
     */
    private static final double PATHABLE_APPROACH_MARGIN = 0.75D;
    /**
     * Blocks short of the intended cruise altitude below which the far leg of the long approach
     * climbs straight up before flying horizontally (see {@link #steerLongApproach}) — direct
     * {@code MoveControl} steering has no obstacle avoidance at all, so an approach that starts
     * inside a cave, a ravine, or under canopy gains altitude first rather than flying straight
     * through whatever is directly ahead.
     */
    private static final double APPROACH_CLIMB_TRIGGER = 4.0D;
    /** How often the far leg samples whether it is actually closing the gap; see {@link #trackApproachProgress}. */
    private static final int APPROACH_PROGRESS_CHECK_INTERVAL = 40;
    /**
     * Minimum combined blocks (horizontal distance closed plus climb deficit closed) the far leg
     * must show since the last sample to count as making progress, rather than being wedged
     * against geometry that direct steering cannot route around. Deliberately lenient — this only
     * needs to catch genuinely zero net progress, not merely slow progress.
     */
    private static final double APPROACH_MIN_PROGRESS = 1.0D;
    /**
     * Extra cruise altitude added each time the far leg is judged stuck, trying to climb clear of
     * whatever it is wedged against. Sheds back down by the same step on each subsequent tick that
     * IS making progress, so a temporary obstacle-clearing climb does not permanently inflate
     * cruising altitude for the rest of an otherwise-clear flight.
     */
    private static final double APPROACH_CLIMB_BONUS_STEP = 6.0D;
    /** Hard ceiling on the cumulative climb bonus above — a genuinely wedged bird is not steered toward build height forever. */
    private static final double APPROACH_MAX_CLIMB_BONUS = 48.0D;
    /**
     * Consecutive no-progress samples (~20 s at the default check interval) after which the far
     * leg gives up on the current engagement entirely rather than holding {@code MOVE|LOOK} on a
     * bird that is never going to arrive — see {@link #abandonStuckApproach()}. This is the long
     * approach's equivalent of {@link VultureConfig#DESCENT_TIMEOUT_TICKS}'s stuck-recovery role
     * for the (much shorter, already-pathable) descent leg.
     */
    private static final int APPROACH_ABANDON_STUCK_SAMPLES = 10;
    private static final double LANDING_DISTANCE_SQ = 1.25D * 1.25D;
    /** Same displacement sensitivity used by AMFlyCorpseAttractionGoal's panic check. */
    private static final double CORPSE_MOVE_EPSILON_SQ = 0.02D * 0.02D;

    private final Vulture vulture;
    private final INaturalistVultureFeeder phaseCarrier;
    /**
     * Owns this goal's own landed-call ("purring") episode -- PERCHED/FEEDING/EATING all count as
     * one continuous landed episode; see {@link VultureLandedCallScheduler}'s own javadoc for why
     * {@code NaturalistVultureBeakFeedGoal} owns a completely separate instance rather than
     * sharing this one.
     */
    private final VultureLandedCallScheduler landedCallScheduler = new VultureLandedCallScheduler();

    private VulturePhase phase = VulturePhase.IDLE;
    @Nullable
    private Player circlingPlayer;
    @Nullable
    private CorpseEntity corpse;

    /** Death-point handoff state. It is positional by design; no owner UUID/profile is consulted. */
    @Nullable
    private Vec3 handoffPos;
    private int handoffTicks;

    private double desiredOrbitAngle;
    private int orbitDirection;
    private boolean approachingOrbit;
    private double lastObservedOrbitAngle;
    private boolean hasObservedOrbitAngle;
    private double completedOrbitRadians;
    private int pathRecalcCooldown;
    private int descentRetryCooldown;

    /**
     * Far-leg stuck-recovery state for the long approach (see {@link #steerLongApproach} and
     * {@link #trackApproachProgress}). All four fields are reset together in
     * {@link #resetOrbitProgress()} at the start of every fresh engagement, exactly like the orbit
     * fields above them — NOT in {@link #stop()}. A brief interruption from the higher-priority
     * native theft goal mid-approach should not erase real, already-accumulated stuck evidence any
     * more than {@link #stop()} erases the disturbance-tracking baseline.
     */
    private double approachClimbBonus;
    private int approachStuckSamples;
    /** -1 means no baseline yet for the current approach attempt. */
    private double lastApproachWorkRemaining = -1.0D;
    private int approachProgressCheckCooldown;

    /**
     * Ticks a target abandoned by {@link #abandonStuckApproach()} stays suppressed for this
     * individual bird. 1200 = 60 s.
     *
     * <p>Without this, stuck-recovery is a livelock rather than a recovery: {@code
     * abandonStuckApproach()} nulls the engagement, {@code canUse()} runs its acquisition scan on
     * the very next tick, the same unreachable corpse is still the nearest circleable one, and the
     * bird immediately re-acquires it and burns another {@link #APPROACH_ABANDON_STUCK_SAMPLES}
     * samples failing to reach it — forever. The bird would never do anything else again while
     * that corpse existed. Suppression is deliberately per-TARGET rather than a blanket
     * acquisition cooldown, so a bird that gives up on a corpse sealed inside a mountain can still
     * engage a different corpse, or a dying player, on its very next scan.
     */
    private static final int UNREACHABLE_TARGET_COOLDOWN = 1200;

    /**
     * The corpse/player this bird most recently gave up on as unreachable, and how long it stays
     * ignored. Per-bird and non-persistent by design: another vulture with a clearer line to the
     * same body is unaffected, and the suppression lapses on reload rather than permanently
     * blacklisting a body that may since have become reachable (a wall mined out, the corpse
     * pushed by a piston).
     */
    @Nullable
    private UUID unreachableTargetId;
    private int unreachableTargetCooldown;

    private int descentTicks;
    private int perchedTicks;
    private int feedTicks;
    /** Ticks the current {@link VulturePhase#EATING} hold has lasted — see {@link #beginBeakEating}. */
    private int beakFoodTicks;
    private int takeoffTicks;
    @Nullable
    private Vec3 leaseCorpsePos;
    @Nullable
    private Vec3 perchSpot;
    @Nullable
    private Vec3 takeoffTarget;
    private boolean abandonAfterTakeoff;

    /** Persisted across goal stop/start to avoid the fly goal's historical flush oscillation. */
    private boolean waitingForClear;
    private int clearTicks;
    private int threatScanCooldown;
    private double cachedThreatRange = -1.0D;
    @Nullable
    private Player cachedThreat;

    /**
     * Activity tracking for the nearest player — the second half of {@code AMFlyCorpseFleeGoal}'s
     * round-3 lesson, which the first cut of this goal only implemented half of. This revision
     * replaced the original bare "moved more than a tiny epsilon and isn't crouching" test with a
     * richer signal: real-locomotion-speed movement, an actual approach toward the corpse (not
     * just any motion), a proximity-scaled requirement, and a short multi-tick hysteresis window —
     * see {@link #updateDisturbanceTracking()} for the full mechanism and why each half exists.
     *
     * <p>Deliberately NOT cleared in {@link #stop()}, and that now covers every field in this
     * group, not just the position baseline: the fly goal proved that resetting tracking state
     * between engagements makes every fresh approach re-observe the same stationary player with no
     * prior position/distance to compare against, read that as "just moved", and flush again — the
     * exact endless cycle this exists to prevent, just once per return leg instead of continuously.
     * That includes {@link #disturbanceSustainTicks}: an interruption from the higher-priority
     * native theft goal (see {@link #shouldYieldToNativeTheft()}) must not silently erase real,
     * already-accumulated approach evidence just because control briefly changed hands.
     */
    @Nullable
    private Player disturbanceTracked;
    @Nullable
    private Vec3 disturbancePos;
    /**
     * Distance from {@link #disturbanceTracked} to {@link #corpse} as of the last tick that player
     * was tracked. -1 means no baseline yet (first sighting, tracked player just changed, or the
     * corpse was null last tick) — explicitly initialised rather than relying on the primitive
     * default of 0.0, which would otherwise read as a false "already at distance zero" baseline on
     * the very first tick.
     */
    private double disturbanceLastDistanceToCorpse = -1.0D;
    /** Hysteresis accumulator driving {@link #disturbanceActive}; see {@link #updateDisturbanceTracking()}. */
    private int disturbanceSustainTicks;
    private boolean disturbanceActive;

    /** Throttling state for {@link #logDescentBlocked(String)}. */
    @Nullable
    private String lastDescentBlockReason;
    private int descentLogCooldown;

    private int acquireScanCooldown;
    @Nullable
    private Player cachedAcquisitionPlayer;

    /**
     * Creates the one whole-state-machine goal installed by the Naturalist wiring worker.
     * Priority is deliberately not encoded here; the event/wiring layer owns selector priority.
     */
    public NaturalistVultureCorpseGoal(Vulture vulture) {
        this.vulture = vulture;
        this.phaseCarrier = (INaturalistVultureFeeder) vulture;
        this.orbitDirection = vulture.getRandom().nextBoolean() ? 1 : -1;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        // Runs on every tick this goal is NOT running; tick() covers the ticks it is. Between them
        // the suppression window always advances, whatever the goal is currently doing.
        tickUnreachableSuppression();
        if (!canVultureRun() || shouldYieldToNativeTheft()) {
            return false;
        }
        if (hasRetainedEngagement()) {
            return true;
        }
        // (c): never start a FRESH corpse engagement while the bird still carries real food away
        // from a previous one -- NaturalistVultureBeakFeedGoal owns the bird until that food is
        // gone. Checked AFTER hasRetainedEngagement(), not before: a bird already
        // PERCHED/FEEDING/EATING on a corpse is a RETAINED engagement and returns above regardless
        // of what's in its beak, so the legitimate on-corpse case in (a) is never affected by this.
        if (NaturalistVultureBeakFood.hasCarriedFood(vulture)) {
            return false;
        }
        return scanForEngagement();
    }

    @Override
    public boolean canContinueToUse() {
        if (!canVultureRun() || shouldYieldToNativeTheft()) {
            return false;
        }
        return hasRetainedEngagement();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        // Feed-cycle, animation and clear-area values are specified in real ticks, not reduced AI ticks.
        return true;
    }

    @Override
    public void start() {
        if (phase == VulturePhase.IDLE) {
            setPhase(VulturePhase.CIRCLING);
        } else {
            // stop() parks only the visual carrier at IDLE; resume the retained internal state.
            phaseCarrier.buildingbridges$setVulturePhase(phase.ordinal());
        }
        pathRecalcCooldown = 0;
    }

    @Override
    public void stop() {
        releaseLease();
        vulture.getNavigation().stop();
        // Idempotent safety net -- restores ambientSoundTime if beginTakeoff() didn't already run
        // (e.g. the selector stops this goal outright while still PERCHED/FEEDING/EATING).
        landedCallScheduler.exitLanded(vulture);

        // Selector interruption while physically pinned must resume airborne/circling, never leave
        // the bird believing it is still feeding after its reservation has been released.
        if (phase == VulturePhase.DESCENDING
                || phase == VulturePhase.PERCHED
                || phase == VulturePhase.FEEDING) {
            setPhase(VulturePhase.CIRCLING);
            resetOrbitProgress();
        }
        // VulturePhase.EATING is deliberately ABSENT from the reset-to-CIRCLING list above -- see
        // beginTakeoff()'s "(b)" comment: a bird holding real beak food must depart, never resume
        // circling. hasRetainedEngagement() protects EATING the same way it protects the three
        // phases above (one grace tick to react), which lets tickEating()'s own validation route
        // through beginTakeoff() -- and therefore the forced-abandon path -- BEFORE
        // canContinueToUse() can ever go false while still EATING, so stop() should never actually
        // observe phase == EATING in practice. If it ever does, falling through here leaves the
        // internal phase field stale rather than wrongly resuming circling -- harmless, since every
        // real reacquisition (acquireCorpse()/acquirePlayer()/beginDeathHandoff()) calls setPhase()
        // fresh regardless of whatever stale value this field already holds.

        if (corpse != null && !isCircleableCorpse(corpse)) {
            corpse = null;
        }
        if (circlingPlayer != null && !isEligibleLivingPlayer(circlingPlayer)) {
            if (!circlingPlayer.isAlive()) {
                beginDeathHandoff(circlingPlayer.position());
            } else {
                circlingPlayer = null;
            }
        }

        // Clear-area/threat fields intentionally survive. IDLE here is only the render-side pose
        // while a native goal owns MOVE/LOOK, not a destructive reset of the retained engagement.
        phaseCarrier.buildingbridges$setVulturePhase(VulturePhase.IDLE.ordinal());
    }

    @Override
    public void tick() {
        // See canUse(): between the two, the suppression window advances every tick.
        tickUnreachableSuppression();
        if (phase == VulturePhase.IDLE) {
            setPhase(VulturePhase.CIRCLING);
        }

        // Must run EVERY tick, before any phase logic can return early. Movement is judged
        // tick-to-tick against the current baseline, so a phase that skipped this (waitingForClear
        // returns before the descent gate, for instance) would leave a stale position behind and
        // make the next comparison report a large bogus delta.
        updateDisturbanceTracking();

        if (holdsLease() && hasCorpseMoved()) {
            beginTakeoff(false, false);
        } else if (holdsLease() && isVultureInLiquid()) {
            // A direct positional pin can physically defeat FloatGoal, even though FloatGoal's
            // JUMP flag does not conflict with this MOVE|LOOK goal. Release before moving at all.
            beginTakeoff(false, false);
        }

        switch (phase) {
            case CIRCLING -> tickCircling();
            case DESCENDING -> tickDescending();
            case PERCHED -> tickPerched();
            case FEEDING -> tickFeeding();
            case EATING -> tickEating();
            case TAKEOFF -> tickTakeoff();
            case IDLE -> { /* Transitioned above. */ }
        }
    }

    /** Literal copy of Naturalist's native theft precondition; intentionally not config-driven. */
    private boolean shouldYieldToNativeTheft() {
        if (!(vulture.getTarget() instanceof Player target)) {
            return false;
        }
        return target.getHealth() <= 6.0F
                && !target.getMainHandItem().isEmpty()
                && vulture.getMainHandItem().isEmpty();
    }

    private boolean canVultureRun() {
        return VultureConfig.bridgeEnabled() && vulture.isAlive() && !vulture.isRemoved() && !vulture.level().isClientSide;
    }

    /**
     * Revalidates retained references without a world scan. A just-dead player starts the short
     * delayed handoff here so {@code canContinueToUse()} does not stop the goal one tick too early.
     */
    private boolean hasRetainedEngagement() {
        if (abandonAfterTakeoff && phase == VulturePhase.TAKEOFF) {
            return true;
        }
        if (handoffPos != null) {
            return handoffTicks <= HANDOFF_SCAN_WINDOW;
        }
        if (circlingPlayer != null) {
            if (!circlingPlayer.isAlive()) {
                beginDeathHandoff(circlingPlayer.position());
                return true;
            }
            if (isEligibleLivingPlayer(circlingPlayer)) {
                return true;
            }
            circlingPlayer = null;
        }
        if (corpse != null) {
            if (isCircleableCorpse(corpse)) {
                return true;
            }
            // Active reserved/pinned states must get one tick to perform their explicit takeoff.
            // Returning false here would make GoalSelector call stop() first and visually strand
            // the bird in IDLE when a corpse collapses or is removed mid-cycle.
            if (phase == VulturePhase.DESCENDING
                    || phase == VulturePhase.PERCHED
                    || phase == VulturePhase.FEEDING
                    || phase == VulturePhase.EATING
                    || phase == VulturePhase.TAKEOFF) {
                return true;
            }
            releaseLease();
            corpse = null;
        }
        return false;
    }

    /** Throttled acquisition scan; player lookup always uses Level#getNearestPlayer. */
    private boolean scanForEngagement() {
        if (acquireScanCooldown-- > 0) {
            if (cachedAcquisitionPlayer != null && isEligibleLivingPlayer(cachedAcquisitionPlayer)) {
                acquirePlayer(cachedAcquisitionPlayer);
                return true;
            }
            return false;
        }

        acquireScanCooldown = ACQUIRE_SCAN_INTERVAL + vulture.getRandom().nextInt(ACQUIRE_SCAN_JITTER);
        double range = VultureConfig.getEffectiveCorpseDetectRange();
        cachedAcquisitionPlayer = vulture.level().getNearestPlayer(
                vulture.getX(), vulture.getY(), vulture.getZ(), range,
                entity -> entity instanceof Player player && isEligibleLivingPlayer(player));
        CorpseEntity nearestCorpse = findNearestCircleableCorpse(vulture.position(), range);

        // A currently dying player is the primary story beat; an existing corpse is the fallback.
        // Choosing purely by distance could make a bird ignore the player it is meant to hand off
        // from merely because an unrelated old corpse is one block closer.
        if (cachedAcquisitionPlayer != null) {
            acquirePlayer(cachedAcquisitionPlayer);
        } else if (nearestCorpse != null) {
            acquireCorpse(nearestCorpse);
        } else {
            return false;
        }
        return true;
    }

    private void acquirePlayer(Player player) {
        releaseLease();
        corpse = null;
        circlingPlayer = player;
        handoffPos = null;
        waitingForClear = false;
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
    }

    private void acquireCorpse(@Nullable CorpseEntity found) {
        releaseLease();
        circlingPlayer = null;
        corpse = found;
        handoffPos = null;
        waitingForClear = false;
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
    }

    private void beginDeathHandoff(Vec3 deathPos) {
        circlingPlayer = null;
        releaseLease();
        handoffPos = deathPos;
        handoffTicks = 0;
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
    }

    private void tickCircling() {
        if (handoffPos != null) {
            tickDeathHandoff();
            return;
        }

        Vec3 anchor;
        if (circlingPlayer != null) {
            if (!circlingPlayer.isAlive()) {
                beginDeathHandoff(circlingPlayer.position());
                return;
            }
            if (!isEligibleLivingPlayer(circlingPlayer)) {
                circlingPlayer = null;
                setPhase(VulturePhase.IDLE);
                return;
            }
            anchor = circlingPlayer.position();
            driveOrbit(anchor);
            return;
        }

        if (corpse == null || !isCircleableCorpse(corpse)) {
            releaseLease();
            corpse = null;
            setPhase(VulturePhase.IDLE);
            return;
        }
        anchor = corpse.position();

        if (waitingForClear) {
            updateClearAreaState();
        }
        driveOrbit(anchor);

        // MUST come immediately after driveOrbit. That call can reach abandonStuckApproach()
        // (driveOrbit -> steerLongApproach -> trackApproachProgress), which nulls `corpse`, clears
        // `waitingForClear` and parks the phase at IDLE *mid-tick*. Everything below this point
        // dereferences `corpse` -- and because the abandon also clears `waitingForClear`, the
        // else-if chain below skips its first branch and walks straight into
        // corpse.hasOpenCorpseMenu() on a null reference, which is an unhandled NPE inside a goal
        // tick, i.e. a hard server crash. The top-of-method null check does NOT cover this: it runs
        // before driveOrbit, not after. Bail out for this tick; the goal re-evaluates next tick.
        if (corpse == null || phase != VulturePhase.CIRCLING) {
            return;
        }

        if (descentRetryCooldown > 0) {
            descentRetryCooldown--;
            return;
        }
        String block = null;
        if (waitingForClear) {
            block = "waiting for the player to clear the area";
        } else if (!VultureConfig.ENABLE_CORPSE_FEEDING.get()) {
            block = "enableCorpseFeeding=false in the BuildingBridges vulture config";
        } else if (corpse.hasOpenCorpseMenu()) {
            block = "a player has the corpse menu open";
        } else if (!CorpseVultureAccessibility.isFeedable(corpse)) {
            block = "corpse not feedable yet (stage " + corpse.getDecayStage()
                    + "; feeding needs EARLY_DECAY..ADVANCED_DECAY, or set "
                    + "debugVulturesIgnoreDecayStage=true to test immediately)";
        } else if (completedCircles() < VultureConfig.MIN_CIRCLES_BEFORE_DESCENT.get()) {
            block = "only " + completedCircles() + " full orbit(s) measured, needs "
                    + VultureConfig.MIN_CIRCLES_BEFORE_DESCENT.get();
        }
        if (block != null) {
            logDescentBlocked(block);
            return;
        }

        // Do not land into a DISTURBED flush radius. Activity-gated, not proximity-gated: a player
        // standing still (or crouching) beside the body must not block the descent, or the vulture
        // orbits forever — see updateDisturbanceTracking() for the full reasoning.
        if (scanForDisturbance(VultureConfig.NAT_FLUSH_RADIUS.get()) != null) {
            logDescentBlocked("a moving player is inside natFlushRadius");
            waitingForClear = true;
            clearTicks = 0;
            return;
        }

        if (!corpse.reserveFeedingSlot(vulture.getUUID())) {
            descentRetryCooldown = PATH_RECALC_INTERVAL;
            return;
        }
        int slotIndex = corpse.getFeedingSlotIndex(vulture.getUUID());
        if (slotIndex < 0) {
            releaseLease();
            descentRetryCooldown = PATH_RECALC_INTERVAL;
            return;
        }

        leaseCorpsePos = corpse.position();
        perchSpot = calculatePerchSpot(corpse, slotIndex);
        descentTicks = 0;
        pathRecalcCooldown = 0;
        setPhase(VulturePhase.DESCENDING);
    }

    private void tickDeathHandoff() {
        Vec3 deathPos = handoffPos;
        if (deathPos == null) return;

        handoffTicks++;
        driveOrbit(deathPos);
        if (handoffTicks < HANDOFF_INITIAL_DELAY) {
            return;
        }
        if (handoffTicks <= HANDOFF_SCAN_WINDOW
                && (handoffTicks - HANDOFF_INITIAL_DELAY) % HANDOFF_SCAN_INTERVAL == 0) {
            CorpseEntity found = findNearestCircleableCorpse(deathPos, HANDOFF_SCAN_RADIUS);
            if (found != null) {
                corpse = found;
                handoffPos = null;
                handoffTicks = 0;
                resetOrbitProgress();
                return;
            }
        }
        if (handoffTicks > HANDOFF_SCAN_WINDOW) {
            handoffPos = null;
            setPhase(VulturePhase.IDLE);
        }
    }

    /**
     * The long approach is a hybrid: direct-control steering while genuinely out of pathable
     * range (see {@link #steerLongApproach}), real {@code navigation.moveTo} once within it, and
     * the continuously advancing orbit point is always direct-control since pathfinding a moving
     * tangent point would just cause path churn. See this class's javadoc for why the hybrid is
     * necessary at all.
     */
    private void driveOrbit(Vec3 anchor) {
        double radius = VultureConfig.CIRCLE_RADIUS.get();
        double circleY = anchor.y + VultureConfig.CIRCLE_ALTITUDE.get();
        Vec3 desired = new Vec3(
                anchor.x + Math.cos(desiredOrbitAngle) * radius,
                circleY,
                anchor.z + Math.sin(desiredOrbitAngle) * radius);

        if (approachingOrbit) {
            if (vulture.distanceToSqr(desired) <= 4.0D) {
                // The far leg (see below) never needs to satisfy this tolerance itself -- it hands
                // over to real pathfinding well before the target is this close, so this arrival
                // check's reliability is unchanged from before the hybrid approach existed.
                approachingOrbit = false;
                vulture.getNavigation().stop();
                hasObservedOrbitAngle = false;
                approachClimbBonus = 0.0D;
                approachStuckSamples = 0;
            } else if (horizontalDistance(vulture.position(), desired) > pathableApproachRange()) {
                steerLongApproach(desired, circleY);
            } else if (pathRecalcCooldown-- <= 0) {
                pathRecalcCooldown = PATH_RECALC_INTERVAL;
                vulture.getNavigation().moveTo(desired.x, desired.y, desired.z, LONG_APPROACH_SPEED);
            }
        } else {
            desiredOrbitAngle = normalizeAngle(desiredOrbitAngle + orbitDirection * ORBIT_STEP_RADIANS);
            desired = new Vec3(
                    anchor.x + Math.cos(desiredOrbitAngle) * radius,
                    circleY,
                    anchor.z + Math.sin(desiredOrbitAngle) * radius);
            vulture.getMoveControl().setWantedPosition(desired.x, desired.y, desired.z, ORBIT_MOVE_SPEED);
            measureCompletedOrbit(anchor, circleY, radius);

            double horizontal = horizontalDistance(vulture.position(), anchor);
            if (horizontal > radius * 2.25D
                    || Math.abs(vulture.getY() - circleY) > VultureConfig.CIRCLE_ALTITUDE.get()) {
                approachingOrbit = true;
                pathRecalcCooldown = 0;
                hasObservedOrbitAngle = false;
            }
        }
        vulture.getLookControl().setLookAt(anchor.x, anchor.y, anchor.z);
    }

    /**
     * The vulture's live, attribute-derived pathable range — see this class's javadoc and
     * {@link #PATHABLE_APPROACH_MARGIN}. Read every call rather than cached, since it is cheap
     * (one attribute lookup) and this keeps it correct if anything ever changes the attribute at
     * runtime.
     */
    private double pathableApproachRange() {
        return vulture.getAttributeValue(Attributes.FOLLOW_RANGE) * PATHABLE_APPROACH_MARGIN;
    }

    /**
     * Direct {@code MoveControl} steering for the far leg of the long approach —
     * {@code navigation.moveTo} cannot solve a path this far out at all (see this class's javadoc:
     * {@code PathFinder.findPath} refuses to expand any node at or beyond the mob's live
     * {@code FOLLOW_RANGE} from its start position). {@code MoveControl} has no such limit — it is
     * exactly what the steady-state orbit already uses.
     *
     * <p>No pathfinding means no obstacle avoidance, so this climbs to a safe cruising altitude
     * ({@code circleY} plus any accumulated {@link #approachClimbBonus}) before flying
     * horizontally rather than covering ground at whatever altitude it happened to acquire the
     * target at, and feeds {@link #trackApproachProgress} to detect a genuine lack of progress and
     * escalate the cruising altitude, eventually giving up on the engagement entirely (see
     * {@link #abandonStuckApproach()}) rather than holding {@code MOVE|LOOK} on a bird that will
     * never arrive.
     */
    private void steerLongApproach(Vec3 desired, double circleY) {
        // Guarantee no stale pathed leg (left over from a previous near-branch tick, e.g. if the
        // target moved back out of pathable range) fights this tick's direct steering -- cheap,
        // PathNavigation#stop() is just a field clear.
        vulture.getNavigation().stop();

        double cruiseY = circleY + approachClimbBonus;
        boolean needsClimb = (cruiseY - vulture.getY()) > APPROACH_CLIMB_TRIGGER;
        Vec3 steerTarget = needsClimb
                ? new Vec3(vulture.getX(), cruiseY, vulture.getZ())
                : new Vec3(desired.x, cruiseY, desired.z);
        vulture.getMoveControl().setWantedPosition(steerTarget.x, steerTarget.y, steerTarget.z, LONG_APPROACH_SPEED);

        double horizontalRemaining = horizontalDistance(vulture.position(), desired);
        double climbRemaining = Math.max(0.0D, cruiseY - vulture.getY());
        trackApproachProgress(horizontalRemaining + climbRemaining);
    }

    /**
     * Samples whether the far leg of the long approach is actually closing the gap. The "work
     * remaining" figure combines horizontal distance and climb deficit (see
     * {@link #steerLongApproach}) rather than 3D distance to the fixed orbit point, so a bird that
     * is legitimately busy climbing — which does not reduce horizontal distance, and can even
     * transiently increase 3D distance to a not-yet-elevated target point while
     * {@link #approachClimbBonus} is positive — is never mistaken for one that is stuck.
     *
     * <p>Runs every {@link #APPROACH_PROGRESS_CHECK_INTERVAL} ticks. Real progress resets the
     * stuck counter and starts shedding the climb bonus by {@link #APPROACH_CLIMB_BONUS_STEP}, so
     * a temporary obstacle-clearing climb does not permanently inflate cruising altitude for the
     * rest of an otherwise-clear flight -- by the time the bird is close enough to hand over to
     * real pathfinding (see {@link #driveOrbit(Vec3)}), any lingering bonus is either gone or a
     * short, ordinary partial-path descent for {@code navigation.moveTo} to finish off, exactly
     * the kind of short hop it already handles correctly. No progress for
     * {@link #APPROACH_ABANDON_STUCK_SAMPLES} consecutive checks abandons the engagement entirely.
     */
    private void trackApproachProgress(double workRemaining) {
        if (approachProgressCheckCooldown-- > 0) {
            return;
        }
        approachProgressCheckCooldown = APPROACH_PROGRESS_CHECK_INTERVAL;

        if (lastApproachWorkRemaining < 0.0D) {
            // First sample for this attempt -- nothing to compare against yet.
            lastApproachWorkRemaining = workRemaining;
            return;
        }

        if (lastApproachWorkRemaining - workRemaining >= APPROACH_MIN_PROGRESS) {
            approachStuckSamples = 0;
            approachClimbBonus = Math.max(0.0D, approachClimbBonus - APPROACH_CLIMB_BONUS_STEP);
        } else {
            approachStuckSamples++;
            approachClimbBonus = Math.min(APPROACH_MAX_CLIMB_BONUS, approachClimbBonus + APPROACH_CLIMB_BONUS_STEP);
            if (approachStuckSamples >= APPROACH_ABANDON_STUCK_SAMPLES) {
                abandonStuckApproach();
                return;
            }
        }
        lastApproachWorkRemaining = workRemaining;
    }

    /**
     * The long approach made no real progress even after climbing to {@link #APPROACH_MAX_CLIMB_BONUS}
     * above the orbit's own altitude -- treat this the same as an invalid target rather than
     * holding {@code MOVE|LOOK} on a bird that will never arrive. Dropping the engagement entirely
     * (not just resetting the climb state and retrying the identical route) lets native goals run
     * for a while and gives the next acquisition scan a chance to re-approach from wherever the
     * bird ends up, which may no longer be wedged against the same obstacle.
     */
    private void abandonStuckApproach() {
        // Record WHAT was given up on before nulling it, or the acquisition scan re-picks the same
        // unreachable target next tick and the bird livelocks. See UNREACHABLE_TARGET_COOLDOWN.
        unreachableTargetId = corpse != null ? corpse.getUUID()
                : circlingPlayer != null ? circlingPlayer.getUUID() : null;
        unreachableTargetCooldown = unreachableTargetId == null ? 0 : UNREACHABLE_TARGET_COOLDOWN;
        if (unreachableTargetId != null) {
            LOGGER.debug("[WhatRemains/Vulture] vulture {} gave up on unreachable target {}; ignoring it for {} ticks",
                    vulture.getId(), unreachableTargetId, UNREACHABLE_TARGET_COOLDOWN);
        }
        releaseLease();
        circlingPlayer = null;
        corpse = null;
        handoffPos = null;
        waitingForClear = false;
        setPhase(VulturePhase.IDLE);
    }

    /**
     * Counts actual directed angular travel near the configured ring, not merely desired points.
     *
     * <p>The acceptance band is deliberately generous. {@code FlyingMoveControl} chases a
     * continuously moving orbit point, so it always lags and wanders — and every tick spent outside
     * the band resets {@link #hasObservedOrbitAngle}, discarding orbit progress entirely. A band
     * tight enough to be "accurate" therefore reads as the vulture never completing a circle and
     * never descending at all, which is strictly worse than occasionally counting a slightly sloppy
     * orbit. The vertical allowance scales with the configured altitude rather than being a fixed
     * 2.5 blocks, because a higher orbit gives the move control more room to overshoot.
     */
    private void measureCompletedOrbit(Vec3 anchor, double circleY, double radius) {
        double horizontal = horizontalDistance(vulture.position(), anchor);
        double radialTolerance = Math.max(3.0D, radius * 0.75D);
        double verticalTolerance = Math.max(4.0D, VultureConfig.CIRCLE_ALTITUDE.get() * 0.75D);
        if (Math.abs(horizontal - radius) > radialTolerance
                || Math.abs(vulture.getY() - circleY) > verticalTolerance) {
            hasObservedOrbitAngle = false;
            return;
        }

        double observed = Math.atan2(vulture.getZ() - anchor.z, vulture.getX() - anchor.x);
        if (hasObservedOrbitAngle) {
            double directedDelta = normalizeAngle(observed - lastObservedOrbitAngle) * orbitDirection;
            completedOrbitRadians = Math.max(0.0D, completedOrbitRadians + directedDelta);
        }
        lastObservedOrbitAngle = observed;
        hasObservedOrbitAngle = true;
    }

    private int completedCircles() {
        return (int) (completedOrbitRadians / (Math.PI * 2.0D));
    }

    private void tickDescending() {
        if (!validateReservedCorpseForLanding()) {
            return;
        }
        if (handleFlushTrigger()) {
            return;
        }

        descentTicks++;
        if (descentTicks > VultureConfig.DESCENT_TIMEOUT_TICKS.get()) {
            abortDescentToCircle();
            return;
        }

        Vec3 target = perchSpot;
        if (target == null) {
            abortDescentToCircle();
            return;
        }
        if (vulture.distanceToSqr(target) <= LANDING_DISTANCE_SQ) {
            completeLanding();
            return;
        }
        if (pathRecalcCooldown-- <= 0) {
            pathRecalcCooldown = PATH_RECALC_INTERVAL;
            vulture.getNavigation().moveTo(target.x, target.y, target.z, MOVE_SPEED);
        }
        vulture.getLookControl().setLookAt(target.x, target.y, target.z);
    }

    /** Landing-time atomic re-check closes the race between descent reservation and arrival. */
    private void completeLanding() {
        if (corpse == null
                || !corpse.isAlive()
                || !CorpseVultureAccessibility.isFeedable(corpse)
                || hasCorpseMoved()
                || isVultureInLiquid()
                || !corpse.reserveFeedingSlot(vulture.getUUID())
                || !corpse.isFeedingSlotHeld(vulture.getUUID())) {
            abortDescentToCircle();
            return;
        }
        int slotIndex = corpse.getFeedingSlotIndex(vulture.getUUID());
        if (slotIndex < 0) {
            abortDescentToCircle();
            return;
        }
        if (handleFlushTrigger()) {
            return;
        }

        // Recompute from the stable slot index, but against the original lease position. If the
        // corpse moved, the epsilon check above already rejected the landing rather than riding it.
        perchSpot = calculatePerchSpot(corpse, slotIndex);
        vulture.getNavigation().stop();
        perchedTicks = 0;
        feedTicks = 0;
        setPhase(VulturePhase.PERCHED);
        pinToPerch();
        // Landed/non-landed boundary -- exactly one entry per episode. The upcoming
        // PERCHED -> FEEDING -> EATING transitions all call tick() below, never this again, so the
        // countdown is preserved across them per the plan's own requirement.
        landedCallScheduler.enterLanded(vulture);
    }

    private void tickPerched() {
        if (!validatePinnedFeeder() || handleFlushTrigger()) {
            return;
        }
        pinToPerch();
        // Run AFTER the validation/flush check above, or a purr could resolve on the very tick a
        // flush/takeoff is also decided this tick.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.VULTURE_PURR.get(),
                VultureConfig.VULTURE_PURR_VOLUME.get().floatValue());
        perchedTicks++;
        if (perchedTicks >= LAND_ANIMATION_TICKS) {
            feedTicks = 0;
            setPhase(VulturePhase.FEEDING);
        }
    }

    private void tickFeeding() {
        if (!validatePinnedFeeder() || handleFlushTrigger()) {
            return;
        }
        pinToPerch();
        // See tickPerched()'s comment -- same "after validation" placement applies here.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.VULTURE_PURR.get(),
                VultureConfig.VULTURE_PURR_VOLUME.get().floatValue());

        feedTicks++;
        if (feedTicks < VultureConfig.FEED_CYCLE_TICKS.get()) {
            return;
        }
        feedTicks = 0;
        runFeedingCycle();
    }

    /**
     * A held reservation is the decay credit: CorpseEntity's own tick multiplies decay by its
     * current lease count. The cycle therefore validates that credit first, then revalidates the
     * corpse separately before each independently mutating effect. Both CorpseEntity methods own
     * their configured chance roll; rolling here as well would accidentally square the chances.
     *
     * <p><b>(a) Beak food.</b> The consumption half now pulls the ACTUAL {@link ItemStack} via
     * {@link CorpseEntity#consumeCarrionFoodItem()} instead of discarding it, but ONLY when the
     * vulture's own mainhand is currently empty — this is the single anti-overwrite gate that
     * protects a native theft item (see this class's javadoc on {@code shouldYieldToNativeTheft})
     * and an already-placed beak-food stack alike; if the hand isn't empty, the corpse's food roll
     * is simply never attempted this cycle (nothing is pulled, nothing is wasted — it will be
     * attempted again next cycle). {@link #dropVultureGore()} is unaffected either way and still
     * rolls independently every cycle, exactly as before.
     */
    private void runFeedingCycle() {
        if (!validateCycleEffect()) return; // decay-credit validation

        if (!validateCycleEffect()) return;
        if (vulture.getMainHandItem().isEmpty() && corpse.canConsumeMoreFood()) {
            ItemStack taken = corpse.consumeCarrionFoodItem();
            if (!taken.isEmpty()) {
                beginBeakEating(taken);
            }
        }

        if (!validateCycleEffect()) return;
        corpse.dropVultureGore();
    }

    /**
     * (a): transitions the perched feeder from a completed feeding-cycle food roll into the
     * {@link VulturePhase#EATING} sub-phase — puts the just-pulled carrion stack visibly in the
     * beak via {@code NaturalistVultureBeakFood#placeBeakFood} (which also resets Vulture's own
     * private {@code ticksSinceEaten} clock so its native ~30s auto-eat timer cannot preempt this
     * feature's own much shorter hold — see {@code VultureTicksSinceEatenAccessor}) and holds it
     * for {@link VultureConfig#BEAK_FOOD_EAT_TICKS} before {@link #tickEating()} finishes the meal.
     */
    private void beginBeakEating(ItemStack stack) {
        NaturalistVultureBeakFood.placeBeakFood(vulture, stack);
        beakFoodTicks = 0;
        setPhase(VulturePhase.EATING);
    }

    /**
     * Holds the {@link VulturePhase#EATING} pin for {@link VultureConfig#BEAK_FOOD_EAT_TICKS} then
     * swallows the beak food and resumes the normal {@link VulturePhase#FEEDING} cycle — reuses
     * {@link #feedTicks} exactly as it already stood when {@link #beginBeakEating} was entered
     * (always 0; {@link #tickFeeding()} resets it immediately before calling
     * {@link #runFeedingCycle()}), so the next ordinary feeding cycle starts fresh rather than
     * double-counting time spent eating. Shares {@link #validatePinnedFeeder()} and
     * {@link #handleFlushTrigger()} with {@link #tickFeeding()}/{@link #tickPerched()} so an
     * interruption here is handled by the exact same validation/flush machinery — including the
     * (b) forced-abandon escalation inside {@link #beginTakeoff}, which keys off this exact phase.
     */
    private void tickEating() {
        if (!validatePinnedFeeder() || handleFlushTrigger()) {
            return;
        }
        pinToPerch();
        // Same landed episode as PERCHED/FEEDING (see completeLanding()'s single enterLanded()
        // call) -- ticking here, not entering again, preserves the countdown across the sub-phase.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.VULTURE_PURR.get(),
                VultureConfig.VULTURE_PURR_VOLUME.get().floatValue());

        beakFoodTicks++;
        if (beakFoodTicks < VultureConfig.BEAK_FOOD_EAT_TICKS.get()) {
            return;
        }
        NaturalistVultureBeakFood.finishBeakFood(vulture);
        beakFoodTicks = 0;
        feedTicks = 0;
        setPhase(VulturePhase.FEEDING);
    }

    private boolean validateCycleEffect() {
        if (corpse != null
                && corpse.isAlive()
                && !corpse.isRemoved()
                && CorpseVultureAccessibility.isFeedable(corpse)
                && corpse.isFeedingSlotHeld(vulture.getUUID())
                && !corpse.hasOpenCorpseMenu()
                && VultureConfig.ENABLE_CORPSE_FEEDING.get()
                && !isVultureInLiquid()
                && !hasCorpseMoved()) {
            return true;
        }
        handlePinnedInvalidation();
        return false;
    }

    /** Player proximity and GUI-open both flush; neither discards a still-circleable corpse. */
    private boolean handleFlushTrigger() {
        if (corpse == null) return false;
        // Activity-gated (see updateDisturbanceTracking): only a player actually DISTURBING the
        // corpse — sustained, speed- and direction-qualified movement, not bare presence or a
        // crouching/motionless onlooker — flushes a settled vulture, matching the fly system's
        // proven "don't gate on bare proximity" lesson. An open corpse menu still flushes
        // unconditionally — that one is about protecting the container's contents from being eaten
        // mid-browse, not about the bird being startled.
        Player threat = scanForDisturbance(VultureConfig.NAT_FLUSH_RADIUS.get());
        if (!corpse.hasOpenCorpseMenu() && threat == null) {
            return false;
        }
        waitingForClear = true;
        clearTicks = 0;
        beginTakeoff(true, false);
        return true;
    }

    private void updateClearAreaState() {
        if (!waitingForClear || corpse == null) return;
        if (corpse.hasOpenCorpseMenu()
                || scanForThreat(VultureConfig.getEffectiveClearAreaRadius()) != null) {
            clearTicks = 0;
            return;
        }
        clearTicks++;
        if (clearTicks >= VultureConfig.CLEAR_AREA_TICKS.get()) {
            waitingForClear = false;
            clearTicks = 0;
        }
    }

    private void tickTakeoff() {
        if (corpse != null && !isCircleableCorpse(corpse)) {
            abandonAfterTakeoff = true;
        }
        if (waitingForClear && corpse != null) {
            updateClearAreaState();
        }

        if (takeoffTarget != null) {
            vulture.getMoveControl().setWantedPosition(
                    takeoffTarget.x, takeoffTarget.y, takeoffTarget.z, MOVE_SPEED);
            vulture.getLookControl().setLookAt(takeoffTarget.x, takeoffTarget.y, takeoffTarget.z);
        }
        takeoffTicks++;
        if (takeoffTicks < TAKEOFF_ANIMATION_TICKS) {
            return;
        }

        takeoffTicks = 0;
        takeoffTarget = null;
        if (abandonAfterTakeoff) {
            abandonAfterTakeoff = false;
            corpse = null;
            waitingForClear = false;
            setPhase(VulturePhase.IDLE);
            return;
        }
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
    }

    private boolean validateReservedCorpseForLanding() {
        if (corpse == null || !corpse.isAlive() || corpse.isRemoved()) {
            beginTakeoff(false, true);
            return false;
        }
        if (!CorpseVultureAccessibility.isCircleable(corpse)) {
            beginTakeoff(false, true);
            return false;
        }
        if (!CorpseVultureAccessibility.isFeedable(corpse)
                || !VultureConfig.ENABLE_CORPSE_FEEDING.get()
                || !corpse.isFeedingSlotHeld(vulture.getUUID())
                || hasCorpseMoved()
                || isVultureInLiquid()) {
            abortDescentToCircle();
            return false;
        }
        return true;
    }

    private boolean validatePinnedFeeder() {
        if (corpse != null
                && corpse.isAlive()
                && !corpse.isRemoved()
                && CorpseVultureAccessibility.isFeedable(corpse)
                && VultureConfig.ENABLE_CORPSE_FEEDING.get()
                && corpse.isFeedingSlotHeld(vulture.getUUID())
                && !hasCorpseMoved()
                && !isVultureInLiquid()) {
            return true;
        }
        handlePinnedInvalidation();
        return false;
    }

    private void handlePinnedInvalidation() {
        boolean canReCircle = corpse != null && isCircleableCorpse(corpse);
        beginTakeoff(false, !canReCircle);
    }

    private void abortDescentToCircle() {
        releaseLease();
        descentRetryCooldown = PATH_RECALC_INTERVAL;
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
    }

    /**
     * (b): the ONLY carve-out to "a vulture never flees a corpse — it only flushes and re-circles."
     * An interrupt that fires while the bird is genuinely holding real beak food ({@link
     * VulturePhase#EATING}, see {@link #beginBeakEating}) escalates into a real abandon instead of
     * the normal flush-and-recircle, so the bird leaves WITH its food rather than snapping back
     * into orbit mid-chew — {@code NaturalistVultureBeakFeedGoal} (plan c) then owns bringing it
     * back down once native flight/wander AI resumes. Every OTHER interrupt path this method is
     * called from (a disturbance before any food has been placed, corpse invalidation, liquid
     * contact, corpse movement) is completely unchanged: {@code abandonCorpse} still drives them
     * exactly as before. The current {@code phase} is read BEFORE {@link #setPhase} overwrites it
     * to {@link VulturePhase#TAKEOFF} below, so this only ever sees the phase this takeoff is
     * departing FROM.
     */
    private void beginTakeoff(boolean requireClear, boolean abandonCorpse) {
        boolean forcedAbandonForFood = phase == VulturePhase.EATING;

        Vec3 anchor = corpse == null ? vulture.position() : corpse.position();
        releaseLease();
        // Idempotent: no-ops if this takeoff is departing DESCENDING/CIRCLING rather than a
        // genuinely landed phase, since enterLanded() was never called for those.
        landedCallScheduler.exitLanded(vulture);
        if (requireClear) {
            waitingForClear = true;
            clearTicks = 0;
        }
        abandonAfterTakeoff = abandonCorpse || forcedAbandonForFood;
        takeoffTicks = 0;
        takeoffTarget = new Vec3(anchor.x,
                anchor.y + VultureConfig.CIRCLE_ALTITUDE.get(), anchor.z);
        vulture.getNavigation().stop();
        setPhase(VulturePhase.TAKEOFF);
    }

    /** The only direct position write in this goal: an absolute landed pin that never rides. */
    private void pinToPerch() {
        if (perchSpot == null || corpse == null) return;
        vulture.setPos(perchSpot.x, perchSpot.y, perchSpot.z);
        vulture.setDeltaMovement(Vec3.ZERO);
        vulture.getLookControl().setLookAt(corpse.getX(), corpse.getY(), corpse.getZ());
    }

    /** Stable slot index maps to a deterministic, distinct angle around the corpse footprint. */
    private Vec3 calculatePerchSpot(CorpseEntity target, int slotIndex) {
        Vec3 base = leaseCorpsePos == null ? target.position() : leaseCorpsePos;
        double radius = Math.max(target.getBbWidth() * 0.65D, vulture.getBbWidth() * 0.6D);
        // Golden-angle spacing avoids opposite pairs collapsing when a config permits many feeders.
        double angle = slotIndex * Math.PI * (3.0D - Math.sqrt(5.0D));
        return new Vec3(
                base.x + Math.cos(angle) * radius,
                target.getBoundingBox().maxY,
                base.z + Math.sin(angle) * radius);
    }

    private boolean holdsLease() {
        return corpse != null && corpse.isFeedingSlotHeld(vulture.getUUID());
    }

    private boolean hasCorpseMoved() {
        return corpse != null && leaseCorpsePos != null
                && corpse.position().distanceToSqr(leaseCorpsePos) > CORPSE_MOVE_EPSILON_SQ;
    }

    private void releaseLease() {
        if (corpse != null) {
            corpse.releaseFeedingSlot(vulture.getUUID());
        }
        leaseCorpsePos = null;
        perchSpot = null;
    }

    private boolean isVultureInLiquid() {
        return vulture.isInWaterOrBubble() || vulture.isInLava();
    }

    private boolean isEligibleLivingPlayer(Player player) {
        if (!player.isAlive() || player.isRemoved() || player.isSpectator()) return false;
        if (isSuppressedTarget(player.getUUID())) return false;
        if (player.level() != vulture.level()) return false;
        // getEffectiveCorpseDetectRange(), not the raw config value: this is the revalidation
        // check a too-small corpseDetectRange would deadlock (defect fix) -- a bird circling at
        // its configured orbit distance must still read as "in range" here every tick.
        double range = VultureConfig.getEffectiveCorpseDetectRange();
        return player.getHealth() <= VultureConfig.CIRCLE_TRIGGER_HEALTH.get()
                && vulture.distanceToSqr(player) <= range * range;
    }

    /** Advances the {@link #UNREACHABLE_TARGET_COOLDOWN} window and clears it once it lapses. */
    private void tickUnreachableSuppression() {
        if (unreachableTargetCooldown > 0 && --unreachableTargetCooldown <= 0) {
            unreachableTargetId = null;
        }
    }

    /** True while this specific target is the one {@link #abandonStuckApproach()} gave up on. */
    private boolean isSuppressedTarget(UUID candidateId) {
        return unreachableTargetCooldown > 0 && candidateId.equals(unreachableTargetId);
    }

    private boolean isCircleableCorpse(CorpseEntity candidate) {
        if (!candidate.isAlive() || candidate.isRemoved() || candidate.level() != vulture.level()) return false;
        if (isSuppressedTarget(candidate.getUUID())) return false;
        // See isEligibleLivingPlayer's comment above -- same revalidation deadlock risk applies here.
        double range = VultureConfig.getEffectiveCorpseDetectRange();
        return vulture.distanceToSqr(candidate) <= range * range
                && CorpseVultureAccessibility.isCircleable(candidate);
    }

    @Nullable
    private CorpseEntity findNearestCircleableCorpse(Vec3 center, double range) {
        AABB search = new AABB(
                center.x - range, center.y - range, center.z - range,
                center.x + range, center.y + range, center.z + range);
        List<CorpseEntity> candidates = vulture.level().getEntitiesOfClass(
                CorpseEntity.class, search,
                candidate -> candidate.isAlive()
                        && !candidate.isRemoved()
                        // Same suppression as isCircleableCorpse: without it the scan keeps
                        // returning the corpse this bird just gave up on, and acquisition churns
                        // (acquire -> revalidate -> release) on every scan until the window lapses.
                        && !isSuppressedTarget(candidate.getUUID())
                        && CorpseVultureAccessibility.isCircleable(candidate));

        CorpseEntity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        double rangeSqr = range * range;
        for (CorpseEntity candidate : candidates) {
            double distance = candidate.position().distanceToSqr(center);
            if (distance <= rangeSqr && distance < nearestDistance) {
                nearestDistance = distance;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /**
     * Reuses a cached nearest-player result until its short cadence expires, or rescans early when
     * that result becomes invalid. Range changes force a scan so switching from flush radius to the
     * larger clear-area radius cannot incorrectly reuse a null result from the smaller query.
     */
    @Nullable
    private Player scanForThreat(double range) {
        if (corpse == null) return null;
        boolean sameRange = Double.compare(cachedThreatRange, range) == 0;
        if (sameRange && threatScanCooldown-- > 0) {
            if (cachedThreat == null) return null;
            if (isLivePhysicalPlayer(cachedThreat)
                    && cachedThreat.distanceToSqr(corpse) <= range * range) {
                return cachedThreat;
            }
        }

        cachedThreatRange = range;
        threatScanCooldown = PLAYER_SCAN_INTERVAL;
        cachedThreat = vulture.level().getNearestPlayer(
                corpse.getX(), corpse.getY(), corpse.getZ(), range,
                entity -> entity instanceof Player player && isLivePhysicalPlayer(player));
        return cachedThreat;
    }

    private boolean isLivePhysicalPlayer(Player player) {
        return player.isAlive() && !player.isRemoved() && !player.isSpectator();
    }

    /**
     * Minimum per-tick closing distance (blocks) toward the corpse that counts as a genuine
     * approach rather than measurement noise (eye-height/hitbox wobble, sub-block jitter in
     * repeated distance reads). Not config-exposed: unlike
     * {@code VultureConfig#DISTURBANCE_MOVE_THRESHOLD} this is a noise filter on the derived
     * distance-delta, not a gameplay tuning knob.
     */
    private static final double DISTURB_APPROACH_EPSILON = 0.02D;

    /** Ticks between repeats of the same descent-blocked reason, so a permanently blocked vulture
     *  logs roughly once every two seconds instead of twenty times a second. */
    private static final int DESCENT_LOG_INTERVAL = 40;

    /**
     * Explains, at DEBUG, why a circling vulture did not begin its descent this tick.
     *
     * <p>"It circles but never lands" has several genuinely different causes — a corpse that is
     * still FRESH, an orbit the move control never completes cleanly, a nearby player, an open
     * menu, a disabled config — and they are indistinguishable in-game. Naming the specific gate
     * turns the next playtest into one {@code grep "[WhatRemains/Vulture]" run/logs/debug.log}
     * instead of a guessing game. Throttled per reason: a changed reason logs immediately, an
     * unchanged one waits out {@link #DESCENT_LOG_INTERVAL}.
     */
    private void logDescentBlocked(String reason) {
        if (!LOGGER.isDebugEnabled()) return;
        boolean changed = !reason.equals(lastDescentBlockReason);
        if (!changed && descentLogCooldown-- > 0) return;
        descentLogCooldown = DESCENT_LOG_INTERVAL;
        lastDescentBlockReason = reason;
        LOGGER.debug("[WhatRemains/Vulture] vulture {} circling corpse {} but not descending: {}",
                vulture.getId(), corpse == null ? -1 : corpse.getId(), reason);
    }

    /**
     * Recomputes whether the nearest player is actively DISTURBING the corpse, as opposed to merely
     * being near it or moving in some unrelated way.
     *
     * <p><b>This is the fix for "vultures circle forever and never land."</b> The very first cut
     * treated any live player inside the flush radius as a blocker, so a player who simply stood
     * there watching — the single most likely thing a player does after dying next to their own
     * corpse — permanently prevented descent. That was fixed once already by requiring the player
     * to be moving AND not crouching, but that fix was itself too sensitive: its epsilon (0.01,
     * i.e. 0.1 blocks/tick) sits BELOW vanilla walking speed, so mouse-look-adjacent drift, a slab
     * edge settling, a single knockback tick, or a player merely wandering nearby all registered as
     * "disturbing" and could flush a landed/feeding bird on the very next qualifying tick. This
     * revision replaces that single per-tick boolean with three independent signals, all of which
     * must line up before disturbance accumulates at all:
     *
     * <ol>
     *   <li><b>Speed discrimination.</b> {@code VultureConfig#DISTURBANCE_MOVE_THRESHOLD} (default
     *       0.15 blocks/tick) sits below real walking speed (~0.22 blocks/tick) but above drift and
     *       settling noise, so only genuine locomotion — never idle jitter — can qualify at all.
     *   <li><b>Approach direction, not bare motion.</b> A player walking past, standing still, or
     *       backing away is not a threat; the distance from the tracked player to the corpse is
     *       compared tick-to-tick, and only genuine closing (beyond {@link #DISTURB_APPROACH_EPSILON})
     *       counts as an approach. This is the single highest-value fix: someone who wanders near
     *       the corpse without ever closing on it no longer disturbs anything.
     *   <li><b>Proximity-scaled requirement, not a hard radius wall.</b> How strict the approach
     *       requirement above needs to be depends on how close the player already is, expressed as
     *       a fraction of this species' own flush radius ({@link VultureConfig#NAT_FLUSH_RADIUS}):
     *       within {@code VultureConfig#DISTURBANCE_INNER_BAND_FRACTION} of it, the bird is essentially
     *       sharing the player's space and ANY qualifying movement counts, direction irrelevant.
     *       Between that and {@code VultureConfig#getEffectiveDisturbanceEdgeBandFraction()}, a
     *       normal-speed approach is enough. Beyond that — right at the edge of the flush radius —
     *       only a genuinely committed, sprinting approach registers, so a player merely walking
     *       past near the boundary of the zone never flushes a bird that was never actually
     *       threatened.
     * </ol>
     *
     * <p><b>Temporal hysteresis.</b> A single qualifying tick is still not enough on its own: this
     * method only decides a per-tick boolean, which then feeds {@link #disturbanceSustainTicks}, a
     * small accumulator that must reach {@code VultureConfig#DISTURBANCE_SUSTAIN_TICKS} before
     * {@link #disturbanceActive} goes true, and drains by
     * {@code VultureConfig#DISTURBANCE_DECAY_PER_TICK} on every non-qualifying tick. A stray
     * twitchy tick can no longer, by itself, flush anything — it has to be sustained.
     *
     * <p>A never-before-seen player (first sighting, or the nearest player just changed) has no
     * prior position/distance to compare against and is treated as quiet until a real delta shows
     * up on a later tick, so someone already standing still before the vulture noticed them is
     * never mistaken for having just moved or just started approaching. Mere presence, however
     * close, still does nothing on its own — a motionless observer gets to watch a vulture settle
     * right next to them, which is the intended spectacle.
     */
    private void updateDisturbanceTracking() {
        Player nearest = scanForThreat(VultureConfig.getEffectiveClearAreaRadius());
        if (nearest == null) {
            disturbanceTracked = null;
            disturbancePos = null;
            disturbanceLastDistanceToCorpse = -1.0D;
            disturbanceSustainTicks = 0;
            disturbanceActive = false;
            return;
        }

        Vec3 pos = nearest.position();
        boolean samePlayer = nearest == disturbanceTracked;
        boolean hasMoveBaseline = samePlayer && disturbancePos != null;
        double moveDeltaSq = hasMoveBaseline ? disturbancePos.distanceToSqr(pos) : 0.0D;
        double moveThreshold = VultureConfig.DISTURBANCE_MOVE_THRESHOLD.get();
        boolean movingAtLocomotionSpeed = !nearest.isCrouching()
                && hasMoveBaseline
                && moveDeltaSq >= moveThreshold * moveThreshold;

        double distanceToCorpse = corpse != null ? Math.sqrt(nearest.distanceToSqr(corpse)) : -1.0D;
        boolean hasDistanceBaseline = samePlayer && corpse != null && disturbanceLastDistanceToCorpse >= 0.0D;
        boolean approaching = hasDistanceBaseline
                && (disturbanceLastDistanceToCorpse - distanceToCorpse) > DISTURB_APPROACH_EPSILON;

        boolean qualifies = false;
        if (movingAtLocomotionSpeed && corpse != null) {
            double flushRadius = VultureConfig.NAT_FLUSH_RADIUS.get();
            double proximityFraction = flushRadius > 0.0D
                    ? Math.min(1.0D, distanceToCorpse / flushRadius)
                    : 1.0D;
            double innerBand = VultureConfig.DISTURBANCE_INNER_BAND_FRACTION.get();
            double edgeBand = VultureConfig.getEffectiveDisturbanceEdgeBandFraction();
            if (proximityFraction <= innerBand) {
                // Deep inside the flush radius the bird is essentially sharing the player's space,
                // so any real movement -- lateral, backing away, doesn't matter -- reads as disturbing.
                qualifies = true;
            } else if (proximityFraction <= edgeBand) {
                // Middle ground: presence alone still isn't enough, but a normal-speed approach is.
                qualifies = approaching;
            } else {
                // Near the outer edge of the flush radius: only a genuinely committed, fast
                // approach should register, or a player merely walking past or drifting near the
                // boundary would flush a bird that was never actually under threat.
                qualifies = approaching && nearest.isSprinting();
            }
        }

        int sustainTarget = VultureConfig.DISTURBANCE_SUSTAIN_TICKS.get();
        if (qualifies) {
            disturbanceSustainTicks = Math.min(disturbanceSustainTicks + 1, sustainTarget);
        } else {
            disturbanceSustainTicks = Math.max(0,
                    disturbanceSustainTicks - VultureConfig.DISTURBANCE_DECAY_PER_TICK.get());
        }

        disturbanceTracked = nearest;
        disturbancePos = pos;
        disturbanceLastDistanceToCorpse = distanceToCorpse;
        disturbanceActive = disturbanceSustainTicks >= sustainTarget;
    }

    /**
     * The activity-gated counterpart of {@link #scanForThreat(double)} — returns the nearest player
     * only when they are within {@code range} of the corpse AND currently disturbing it (see
     * {@link #updateDisturbanceTracking()}). Performs no scan of its own; it reads the per-tick
     * tracking state, so calling it from several phases costs nothing.
     *
     * <p>Used for the two decisions that should respond to ACTIVITY: blocking a descent, and
     * flushing a bird that has already landed. {@code updateClearAreaState} deliberately keeps
     * using the raw proximity scan instead — once a bird has actually been flushed, the player has
     * to physically leave the area for it to return, not merely stand still where they are.
     */
    @Nullable
    private Player scanForDisturbance(double range) {
        if (!disturbanceActive || disturbanceTracked == null || corpse == null) {
            return null;
        }
        return disturbanceTracked.distanceToSqr(corpse) <= range * range ? disturbanceTracked : null;
    }

    private void resetOrbitProgress() {
        Vec3 anchor = corpse != null ? corpse.position()
                : circlingPlayer != null ? circlingPlayer.position()
                : handoffPos != null ? handoffPos : vulture.position();
        desiredOrbitAngle = Math.atan2(vulture.getZ() - anchor.z, vulture.getX() - anchor.x);
        orbitDirection = vulture.getRandom().nextBoolean() ? 1 : -1;
        approachingOrbit = true;
        hasObservedOrbitAngle = false;
        completedOrbitRadians = 0.0D;
        pathRecalcCooldown = 0;
        // Fresh engagement, fresh far-leg stuck-recovery state -- see the field group's javadoc.
        approachClimbBonus = 0.0D;
        approachStuckSamples = 0;
        lastApproachWorkRemaining = -1.0D;
        approachProgressCheckCooldown = 0;
    }

    /**
     * The sole transition writer; Naturalist's animation reads this synced ordinal.
     *
     * <p><b>LB-06 §4.3 / D4 hook.</b> A transition INTO {@link VulturePhase#PERCHED} — and only
     * an actual transition, guarded by {@code phase != next} so this never re-fires on every tick
     * spent PERCHED — startles nearby corpse flies via {@link VultureLandingScatter}. Firing on
     * every tick rather than the edge would mean a fled fly could never successfully return and
     * re-land while this vulture keeps feeding, directly contradicting D4. See
     * {@link VultureLandingScatter}'s own javadoc for why this call needs no Alex's-Mobs gate at
     * all — it is a no-op by construction when Alex's Mobs isn't installed.
     */
    private void setPhase(VulturePhase next) {
        boolean changed = phase != next;
        if (changed) {
            phase = next;
        }
        phaseCarrier.buildingbridges$setVulturePhase(next.ordinal());
        if (changed && next == VulturePhase.PERCHED) {
            VultureLandingScatter.onVultureLanded(vulture, corpse);
        }
    }

    private static double horizontalDistance(Vec3 first, Vec3 second) {
        double dx = first.x - second.x;
        double dz = first.z - second.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static double normalizeAngle(double angle) {
        while (angle <= -Math.PI) angle += Math.PI * 2.0D;
        while (angle > Math.PI) angle -= Math.PI * 2.0D;
        return angle;
    }
}
