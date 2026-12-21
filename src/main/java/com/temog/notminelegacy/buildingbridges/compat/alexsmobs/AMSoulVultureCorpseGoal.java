package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.mojang.logging.LogUtils;
import com.github.alexthe666.alexsmobs.entity.EntitySoulVulture;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.CorpseVultureAccessibility;
import com.temog.notminelegacy.buildingbridges.compat.VultureLandedCallScheduler;
import com.temog.notminelegacy.buildingbridges.compat.VultureLandingScatter;
import com.temog.notminelegacy.buildingbridges.compat.VulturePhase;
import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * One whole-state-machine goal for Alex's Mobs' {@code soul_vulture}: acquire, circle, perform the
 * delayed player-death/corpse handoff, descend under a feeding lease, perch, feed, flush, optionally
 * deliver one corpse-defence swoop, and re-circle. It is intentionally not paired with a second
 * flee/perch goal. The target, reservation, flush history, swoop cooldown and orbit counters have
 * to remain in one object or selector stop/start arbitration loses exactly the state needed to
 * prevent oscillation.
 *
 * <p><b>This does not integrate with {@code AICirclePerch}.</b> That native goal cannot express the
 * configured orbit altitude, refuses to run while {@code shouldSwoop()} is true, and owns private
 * timing/radius fields. More importantly, {@code EntitySoulVulture.tick()} treats its native perch
 * position as mutable combat state. This class never reads, writes, redirects, shadows, or derives
 * anything from {@code PERCH_POS}; it drives its own orbit through {@code MoveControl} and keeps its
 * corpse reference exclusively in this server-side goal object.
 *
 * <p><b>Native combat wins real fights.</b> Both selector entry points yield whenever
 * {@link EntitySoulVulture#getLastHurtByMob()} is non-null, so AM's {@code HurtByTargetGoal} and
 * {@code AITackleMelee} retain authority after an actual hit. The only aggression owned here is a
 * single close-range corpse-defence swoop. It releases the corpse lease before diving, uses the
 * configured damage once, records the configured cooldown as an entity-tick deadline, and then
 * returns to corpse circling rather than turning into a sustained attack goal.
 *
 * <p><b>Explicit Nether gate.</b> Normal spawn placement is not a sufficient invariant: eggs,
 * commands and AM config can place this entity elsewhere. Both entry and continuation therefore
 * require {@code level().dimension() == Level.NETHER} while
 * {@link VultureConfig#SOUL_VULTURE_NETHER_ONLY} is enabled.
 *
 * <p><b>Movement and landing follow the proven fly precedents, at two deliberately different
 * speeds.</b> Long-range approach/descent uses {@code navigation.moveTo}, as
 * {@code AMFlyCorpseAttractionGoal} does — but the long cross-map leg specifically flies at
 * {@link #LONG_APPROACH_SPEED}, not full speed. {@code corpseDetectRange} defaults to 100 blocks
 * (see {@code VultureConfig#CORPSE_DETECT_RANGE}), so a bird can now acquire a target from well
 * outside its own orbit; covering that whole distance at full speed reads as a homing missile
 * rather than the intended "linger, don't attract" image. The continuously advancing orbit uses
 * {@code MoveControl.setWantedPosition} at the likewise-unhurried {@link #ORBIT_MOVE_SPEED} — the
 * steady-state circle itself should read as a lazy, ominous loiter, not a brisk patrol. Only the
 * final short hop from orbit into perch range and the takeoff climb use the brisker
 * {@link #MOVE_SPEED}; the defence swoop keeps its own separate, deliberately fast
 * {@link #SWOOP_SPEED}. Direct {@code setPos} plus zero velocity exists only in
 * {@link #pinToPerch()}, matching {@code AMFlyCorpseAttractionGoal.pinToLandedSpot}. Unlike the
 * fly's ride-along pin, corpse displacement beyond a small epsilon immediately releases this goal's
 * UUID lease and takes off; the pin is absolute and never follows the moved body.
 *
 * <p><b>Unlike {@code NaturalistVultureCorpseGoal}, this class needs no hybrid steer/pathfind
 * handover for the long approach.</b> Naturalist's {@code Vulture} inherits {@code Mob}'s default
 * {@code Attributes.FOLLOW_RANGE} of 16.0, which caps how far {@code navigation.moveTo} can
 * actually solve a path — a real problem once {@code corpseDetectRange} defaults to 100 blocks.
 * {@code EntitySoulVulture} sets {@code FOLLOW_RANGE} to 18.0 explicitly, but the real reason this
 * class is unaffected is that its navigation switches to Alex's Mobs' own
 * {@code DirectPathNavigator} whenever {@code isFlying()} is true (which this goal keeps true for
 * the entire circling/approach lifecycle) — and {@code DirectPathNavigator.moveTo} bypasses
 * {@code PathNavigation.createPath}/{@code PathFinder} entirely, forwarding straight to
 * {@code MoveControl.setWantedPosition} with no range limit of any kind, for every call this class
 * makes. Do not "fix" this asymmetry by adding a handover mechanism here; there is nothing to hand
 * over from.
 *
 * <p><b>Obstacle-climb and stuck-abandon recovery, however, IS ported from
 * {@code NaturalistVultureCorpseGoal}.</b> {@code corpseDetectRange} defaulting to 100 blocks lets
 * a Soul Vulture acquire a target well outside its own orbit and behind terrain it cannot see over.
 * Before this, {@link #driveOrbit}'s {@code approachingOrbit} branch called
 * {@code navigation.moveTo(...)} every {@link #PATH_RECALC_INTERVAL} ticks forever, with no
 * progress tracking, no timeout, and no abandon path. Because {@code DirectPathNavigator} does zero
 * obstacle avoidance (see the paragraph above), a bird steered straight into an obstruction never
 * got any closer, {@code approachingOrbit} never cleared, and the goal never yielded, landed, or
 * engaged anything else for as long as that corpse stayed circleable — the bird was functionally
 * dead. {@link #steerLongApproach}, {@link #trackApproachProgress} and
 * {@link #abandonStuckApproach()} port that recovery — climb clear of whatever is directly ahead
 * when progress stalls, and eventually give up on a genuinely unreachable target — but deliberately
 * NOT the pathable/direct near-far handover that same-named methods perform on the Naturalist side:
 * that handover exists purely because {@code Vulture} inherits a 16-block {@code FOLLOW_RANGE} that
 * caps real pathfinding, which has no equivalent here (see above) and would be cargo-culted code
 * with nothing to hand over to. The climb-to-clear behaviour matters MORE here than on the
 * Naturalist side, not less, precisely because it is the ONLY obstacle escape this species has —
 * there is no pathfinder to fall back on. A target given up on this way has its UUID suppressed for
 * {@link #UNREACHABLE_TARGET_COOLDOWN} ticks (see {@link #isSuppressedTarget}), and that suppression
 * is checked by every acquisition path — {@link #isEligibleLivingPlayer}, {@link #isCircleableCorpse}
 * AND {@link #findNearestCircleableCorpse}'s own scan predicate — so a bird that abandons one corpse
 * can still engage a different corpse or a dying player on its very next scan, instead of
 * immediately re-acquiring the same unreachable body and livelocking on it forever.
 *
 * <p><b>Flush tracking persists.</b> Player lookups use throttled, cached
 * {@code Level.getNearestPlayer} calls, never player entity-class AABB scans. The cached threat,
 * clear-area count and waiting flag survive {@link #stop()}, applying the lesson from
 * {@code AMFlyCorpseFleeGoal}: erasing the last threat on every selector interruption creates an
 * endless return/retrigger loop. An open corpse menu enters the same flush-and-wait path so feeding
 * cannot mutate a player's visible container behind its slower menu broadcast.
 *
 * <p>Soul Vulture has no phase carrier and no bespoke feed animation. {@link #phase} is a private
 * server-only field. Perching calls {@link EntitySoulVulture#setFlying(boolean)} with {@code false}
 * to use AM's existing grounded model state and clears an ambient, unprovoked native target while
 * pinned; a real hit is observed by the mandatory yield rule before the next corpse-goal tick.
 *
 * <p><b>LB-06 §4.3 chokepoint.</b> Despite having no phase carrier to push a synced ordinal into,
 * {@link #phase} still gains a private {@code setPhase(VulturePhase)} writer, mirroring
 * {@code NaturalistVultureCorpseGoal}'s own chokepoint of the same name and for the same reason:
 * D4's vulture-landing fly scatter needs exactly one place that reliably fires on the transition
 * INTO {@link VulturePhase#PERCHED}, rather than being scattered across every one of this class's
 * direct {@code phase = ...} writes. Every prior direct write was converted to call it instead;
 * the conversion is mechanical and changes no control flow — see {@link #setPhase(VulturePhase)}.
 */
public class AMSoulVultureCorpseGoal extends Goal {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Widened from 20/10 alongside {@code VultureConfig#CORPSE_DETECT_RANGE}'s default jumping
     * from 32 to 100 blocks — see {@code NaturalistVultureCorpseGoal#ACQUIRE_SCAN_INTERVAL}'s
     * javadoc for the full reasoning (the corpse AABB sweep in
     * {@link #findNearestCircleableCorpse} scales with this range, {@code Level#getNearestPlayer}
     * does not).
     */
    private static final int ACQUIRE_SCAN_INTERVAL = 40;
    private static final int ACQUIRE_SCAN_JITTER = 20;
    private static final int PLAYER_SCAN_INTERVAL = 5;
    private static final int PATH_RECALC_INTERVAL = 20;
    /** Short positional handoff window; owner profile is deliberately never consulted. */
    private static final int HANDOFF_INITIAL_DELAY = 3;
    private static final int HANDOFF_SCAN_WINDOW = 20;
    private static final int HANDOFF_SCAN_INTERVAL = 2;
    private static final double HANDOFF_SCAN_RADIUS = 4.0D;
    /** Soul has no authored clips, but retains a one-tick explicit PERCHED state before FEEDING. */
    private static final int PERCH_SETTLE_TICKS = 1;
    private static final int TAKEOFF_TICKS = 14;
    private static final int SWOOP_TIMEOUT_TICKS = 60;
    private static final double ORBIT_STEP_RADIANS = 0.06D;
    /** Final descent-to-perch hop and the takeoff climb — both short, so full speed reads fine. */
    private static final double MOVE_SPEED = 1.0D;
    /**
     * Speed modifier for the long cross-map {@code navigation.moveTo} leg only, and for the
     * shorter re-approach hop when the bird has wandered too far from its own orbit mid-circle —
     * see this class's javadoc. Deliberately well below {@link #MOVE_SPEED}: a visibly unhurried
     * drift toward a target noticed from far away, not a beeline.
     */
    private static final double LONG_APPROACH_SPEED = 0.55D;
    /**
     * Speed modifier for the steady-state circling motion driven by {@code MoveControl}. Kept
     * below {@link #MOVE_SPEED} so the orbit itself reads as a lazy, ominous loiter once the bird
     * arrives, rather than a brisk patrol.
     */
    private static final double ORBIT_MOVE_SPEED = 0.7D;
    /** Native AITackleMelee uses speed 2.0; reuse that physical dive speed, not its attack logic. */
    private static final double SWOOP_SPEED = 2.0D;
    private static final double LANDING_DISTANCE_SQ = 1.25D * 1.25D;
    private static final double SWOOP_CONTACT_INFLATION = 0.5D;
    private static final double CORPSE_MOVE_EPSILON_SQ = 0.02D * 0.02D;

    /**
     * Blocks short of the intended cruise altitude below which the long approach climbs straight up
     * before flying horizontally (see {@link #steerLongApproach}) — direct {@code MoveControl}
     * steering has no obstacle avoidance at all, so an approach that starts inside a cave, a ravine,
     * or under canopy gains altitude first rather than flying straight through whatever is directly
     * ahead. Ported from {@code NaturalistVultureCorpseGoal#APPROACH_CLIMB_TRIGGER}.
     */
    private static final double APPROACH_CLIMB_TRIGGER = 4.0D;
    /** How often the long approach samples whether it is actually closing the gap; see {@link #trackApproachProgress}. */
    private static final int APPROACH_PROGRESS_CHECK_INTERVAL = 40;
    /**
     * Minimum combined blocks (horizontal distance closed plus climb deficit closed) the long
     * approach must show since the last sample to count as making progress, rather than being
     * wedged against geometry that direct steering cannot route around. Deliberately lenient — this
     * only needs to catch genuinely zero net progress, not merely slow progress.
     */
    private static final double APPROACH_MIN_PROGRESS = 1.0D;
    /**
     * Extra cruise altitude added each time the long approach is judged stuck, trying to climb clear
     * of whatever it is wedged against. Sheds back down by the same step on each subsequent tick
     * that IS making progress, so a temporary obstacle-clearing climb does not permanently inflate
     * cruising altitude for the rest of an otherwise-clear flight.
     */
    private static final double APPROACH_CLIMB_BONUS_STEP = 6.0D;
    /** Hard ceiling on the cumulative climb bonus above — a genuinely wedged bird is not steered toward build height forever. */
    private static final double APPROACH_MAX_CLIMB_BONUS = 48.0D;
    /**
     * Consecutive no-progress samples (~20 s at the default check interval) after which the long
     * approach gives up on the current engagement entirely rather than holding {@code MOVE|LOOK} on
     * a bird that is never going to arrive — see {@link #abandonStuckApproach()}.
     */
    private static final int APPROACH_ABANDON_STUCK_SAMPLES = 10;

    private final EntitySoulVulture vulture;
    /**
     * This species has only ONE goal (unlike Naturalist's two), so there is only ever one landed
     * episode owner. See {@code VultureLandedCallScheduler}'s javadoc for why it is a
     * species-neutral, {@code Mob}-only class rather than something living under
     * {@code compat.naturalist} despite the plan's original "share between the two Naturalist
     * goals" framing.
     */
    private final VultureLandedCallScheduler landedCallScheduler = new VultureLandedCallScheduler();

    /** Private by contract: Soul Vulture has no carrier and no new client animation channel. */
    private VulturePhase phase = VulturePhase.IDLE;
    @Nullable
    private Player circlingPlayer;
    @Nullable
    private CorpseEntity corpse;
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
     * {@link #trackApproachProgress}), ported from the identically-purposed field group in
     * {@code NaturalistVultureCorpseGoal}. Reset together in {@link #resetOrbitProgress()} at the
     * start of every fresh engagement, exactly like the orbit fields above them — NOT in
     * {@link #stop()}, so a brief interruption from real native combat
     * ({@link #shouldYieldToNativeCombat()}) mid-approach cannot erase already-accumulated stuck
     * evidence.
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
     * <p>Without this, stuck-recovery is a livelock rather than a recovery:
     * {@code abandonStuckApproach()} nulls the engagement, the very next acquisition scan finds the
     * same unreachable corpse is still the nearest circleable one, and the bird immediately
     * re-acquires it and burns another {@link #APPROACH_ABANDON_STUCK_SAMPLES} samples failing to
     * reach it — forever. Suppression is deliberately per-TARGET, not a blanket acquisition
     * cooldown, so a bird that gives up on a corpse sealed inside a mountain can still engage a
     * different corpse, or a dying player, on its very next scan.
     */
    private static final int UNREACHABLE_TARGET_COOLDOWN = 1200;

    /**
     * The corpse/player this bird most recently gave up on as unreachable, and how long it stays
     * ignored. Per-bird and non-persistent by design: another vulture with a clearer line to the
     * same body is unaffected, and the suppression lapses on reload rather than permanently
     * blacklisting a body that may since have become reachable.
     */
    @Nullable
    private UUID unreachableTargetId;
    private int unreachableTargetCooldown;

    private int descentTicks;
    private int perchedTicks;
    private int feedTicks;
    private int takeoffTicks;
    @Nullable
    private Vec3 leaseCorpsePos;
    @Nullable
    private Vec3 perchSpot;
    @Nullable
    private Vec3 takeoffTarget;
    private boolean abandonAfterTakeoff;

    /** Never reset merely because GoalSelector stopped this goal. */
    private boolean waitingForClear;
    private int clearTicks;
    private int threatScanCooldown;
    private double cachedThreatRange = -1.0D;
    @Nullable
    private Player cachedThreat;

    /**
     * Activity tracking for the nearest player — see {@code NaturalistVultureCorpseGoal}'s copy for
     * the full reasoning (speed discrimination, approach-direction, proximity-scaled requirement
     * bands, and multi-tick hysteresis). Deliberately NOT cleared in {@link #stop()}, and that now
     * covers every field in this group, not just the position baseline: resetting tracking state
     * between engagements makes each fresh approach re-observe the same stationary player with no
     * prior position/distance, read that as "just moved", and flush again. That includes
     * {@link #disturbanceSustainTicks}: a brief interruption from native combat
     * ({@link #shouldYieldToNativeCombat()}) must not erase real, already-accumulated approach
     * evidence just because control briefly changed hands.
     */
    @Nullable
    private Player disturbanceTracked;
    @Nullable
    private Vec3 disturbancePos;
    /**
     * Distance from {@link #disturbanceTracked} to {@link #corpse} as of the last tick that player
     * was tracked. -1 means no baseline yet — explicitly initialised rather than relying on the
     * primitive default of 0.0, which would otherwise read as a false "already at distance zero"
     * baseline on the very first tick.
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

    /** Corpse-defence attack state, separate from AM's target and native tackle cooldown. */
    @Nullable
    private Player swoopTarget;
    private int swoopTicks;
    private long nextSwoopAllowedTick;

    /** Constructs the state goal; selector priority remains the wiring worker's responsibility. */
    public AMSoulVultureCorpseGoal(EntitySoulVulture vulture) {
        this.vulture = vulture;
        this.orbitDirection = vulture.getRandom().nextBoolean() ? 1 : -1;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        // Runs on every tick this goal is NOT running; tick() covers the ticks it is. Between the
        // two, the unreachable-target suppression window (see UNREACHABLE_TARGET_COOLDOWN) always
        // advances, whatever the goal is currently doing.
        tickUnreachableSuppression();
        if (!canVultureRun() || shouldYieldToNativeCombat()) {
            return false;
        }
        if (hasRetainedEngagement()) {
            return true;
        }
        return scanForEngagement();
    }

    @Override
    public boolean canContinueToUse() {
        if (!canVultureRun() || shouldYieldToNativeCombat()) {
            return false;
        }
        return hasRetainedEngagement();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        if (phase == VulturePhase.IDLE) {
            setPhase(VulturePhase.CIRCLING);
        }
        vulture.setFlying(true);
        pathRecalcCooldown = 0;
    }

    @Override
    public void stop() {
        releaseLease();
        vulture.getNavigation().stop();
        vulture.setTackling(false);
        vulture.setFlying(true);
        // Idempotent safety net, matching NaturalistVultureCorpseGoal#stop()'s own pattern.
        landedCallScheduler.exitLanded(vulture);

        if (swoopTarget != null) {
            swoopTarget = null;
            swoopTicks = 0;
            setPhase(VulturePhase.CIRCLING);
        } else if (phase == VulturePhase.DESCENDING
                || phase == VulturePhase.PERCHED
                || phase == VulturePhase.FEEDING) {
            setPhase(VulturePhase.CIRCLING);
            resetOrbitProgress();
        }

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
        // waitingForClear, clearTicks and cachedThreat intentionally persist across this stop.
    }

    @Override
    public void tick() {
        // See canUse(): between the two, the suppression window advances every tick.
        tickUnreachableSuppression();
        if (phase == VulturePhase.IDLE) {
            setPhase(VulturePhase.CIRCLING);
        }

        // Must run EVERY tick, before any phase logic can return early — movement is judged
        // tick-to-tick against the current baseline, so a skipped tick leaves a stale position and
        // makes the next comparison report a bogus delta.
        updateDisturbanceTracking();

        if (holdsLease() && hasCorpseMoved()) {
            beginTakeoff(false, false);
        } else if (holdsLease() && isVultureInLiquid()) {
            beginTakeoff(false, false);
        }

        switch (phase) {
            case CIRCLING -> tickCircling();
            case DESCENDING -> tickDescending();
            case PERCHED -> tickPerched();
            case FEEDING -> tickFeeding();
            case TAKEOFF -> {
                if (swoopTarget != null) {
                    tickDefenceSwoop();
                } else {
                    tickTakeoff();
                }
            }
            case IDLE -> { /* Transitioned above. */ }
        }
    }

    /** Mandatory literal yield: the corpse goal never competes with combat after a real hit. */
    private boolean shouldYieldToNativeCombat() {
        return vulture.getLastHurtByMob() != null;
    }

    private boolean canVultureRun() {
        if (!VultureConfig.bridgeEnabled()) {
            return false;
        }
        if (!vulture.isAlive() || vulture.isRemoved() || vulture.level().isClientSide) {
            return false;
        }
        return !VultureConfig.SOUL_VULTURE_NETHER_ONLY.get()
                || vulture.level().dimension() == Level.NETHER;
    }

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
            // Let the active state execute its explicit lease release/takeoff path. If this
            // returned false immediately, GoalSelector.stop() would skip the required visible
            // takeoff when a corpse collapsed or was removed underneath a pinned bird.
            if (phase == VulturePhase.DESCENDING
                    || phase == VulturePhase.PERCHED
                    || phase == VulturePhase.FEEDING
                    || phase == VulturePhase.TAKEOFF) {
                return true;
            }
            releaseLease();
            corpse = null;
        }
        return false;
    }

    /** Throttled/cached player acquisition; corpse lookup is a separate entity-type query. */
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

        // Prefer the living low-health player whenever one exists; direct corpse acquisition is a
        // fallback, not a reason to miss the player -> death-position -> new-corpse handoff story.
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
        vulture.setFlying(true);
        vulture.setTackling(false);

        if (handoffPos != null) {
            tickDeathHandoff();
            return;
        }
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
            driveOrbit(circlingPlayer.position());
            return;
        }

        if (corpse == null || !isCircleableCorpse(corpse)) {
            releaseLease();
            corpse = null;
            setPhase(VulturePhase.IDLE);
            return;
        }
        if (waitingForClear) {
            updateClearAreaState();
        }
        driveOrbit(corpse.position());
        if (corpse == null) {
            // driveOrbit() -> steerLongApproach() -> trackApproachProgress() can call
            // abandonStuckApproach() mid-call, which nulls this field. Bail out immediately rather
            // than dereferencing it below.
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

        // A player already inside the close tolerance prevents landing. The defence bite belongs
        // to an actual flush from descent/perch/feed, not to passive high circling.
        if (scanForDisturbance(VultureConfig.SOUL_FLUSH_RADIUS.get()) != null) {
            logDescentBlocked("a moving player is inside soulFlushRadius");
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
        if (handoffTicks < HANDOFF_INITIAL_DELAY) return;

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

    private void driveOrbit(Vec3 anchor) {
        double radius = VultureConfig.CIRCLE_RADIUS.get();
        double circleY = anchor.y + VultureConfig.CIRCLE_ALTITUDE.get();
        Vec3 desired = new Vec3(
                anchor.x + Math.cos(desiredOrbitAngle) * radius,
                circleY,
                anchor.z + Math.sin(desiredOrbitAngle) * radius);

        if (approachingOrbit) {
            if (vulture.distanceToSqr(desired) <= 4.0D) {
                approachingOrbit = false;
                vulture.getNavigation().stop();
                hasObservedOrbitAngle = false;
                approachClimbBonus = 0.0D;
                approachStuckSamples = 0;
            } else {
                steerLongApproach(desired, circleY);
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
     * Direct-steer far leg for the CIRCLING approach, adapted from
     * {@code NaturalistVultureCorpseGoal#steerLongApproach}. No obstacle avoidance exists anywhere
     * in this call chain (see this class's javadoc), so this climbs to a safe cruising altitude
     * ({@code circleY} plus any accumulated {@link #approachClimbBonus}) before flying horizontally,
     * rather than covering ground at whatever altitude the target happened to be noticed at, and
     * feeds {@link #trackApproachProgress} to detect a genuine lack of progress and escalate the
     * cruising altitude — eventually giving up on the engagement entirely (see
     * {@link #abandonStuckApproach()}) rather than holding {@code MOVE|LOOK} on a bird that will
     * never arrive.
     *
     * <p>Unlike Naturalist's copy, the actual steering call stays behind this class's existing
     * {@link #pathRecalcCooldown}/{@link #PATH_RECALC_INTERVAL} throttle instead of firing every
     * tick unconditionally: {@code DirectPathNavigator.moveTo} (see this class's javadoc) just
     * forwards once to {@code MoveControl.setWantedPosition}, which then keeps steering toward that
     * point every entity tick on its own regardless of how often this method re-issues it, so
     * throttling the call costs nothing and matches this file's existing cadence. There is also no
     * {@code navigation.stop()} call at the top the way Naturalist's far leg needs one — that guards
     * against a stale REAL pathfinding leg left over from its near-branch, which does not exist here
     * (this species has no near/far handover at all; see this class's javadoc).
     */
    private void steerLongApproach(Vec3 desired, double circleY) {
        double cruiseY = circleY + approachClimbBonus;
        boolean needsClimb = (cruiseY - vulture.getY()) > APPROACH_CLIMB_TRIGGER;
        Vec3 steerTarget = needsClimb
                ? new Vec3(vulture.getX(), cruiseY, vulture.getZ())
                : new Vec3(desired.x, cruiseY, desired.z);

        if (pathRecalcCooldown-- <= 0) {
            pathRecalcCooldown = PATH_RECALC_INTERVAL;
            vulture.getNavigation().moveTo(steerTarget.x, steerTarget.y, steerTarget.z, LONG_APPROACH_SPEED);
        }

        double horizontalRemaining = horizontalDistance(vulture.position(), desired);
        double climbRemaining = Math.max(0.0D, cruiseY - vulture.getY());
        trackApproachProgress(horizontalRemaining + climbRemaining);
    }

    /**
     * Samples whether the far leg is actually closing the gap, exactly as
     * {@code NaturalistVultureCorpseGoal#trackApproachProgress} does. "Work remaining" combines
     * horizontal distance with climb deficit (see {@link #steerLongApproach}) rather than raw 3D
     * distance to the orbit point, so a bird legitimately busy climbing — which does not reduce
     * horizontal distance, and can even transiently increase 3D distance to a not-yet-elevated
     * target point while {@link #approachClimbBonus} is positive — is never mistaken for one that is
     * stuck.
     *
     * <p>Runs every {@link #APPROACH_PROGRESS_CHECK_INTERVAL} ticks. Real progress resets the stuck
     * counter and starts shedding the climb bonus by {@link #APPROACH_CLIMB_BONUS_STEP}, so a
     * temporary obstacle-clearing climb does not permanently inflate cruising altitude for the rest
     * of an otherwise-clear flight. No progress for {@link #APPROACH_ABANDON_STUCK_SAMPLES}
     * consecutive checks abandons the engagement entirely.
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
     * The long approach made no real progress even after climbing to
     * {@link #APPROACH_MAX_CLIMB_BONUS} above the orbit's own altitude — treat this the same as an
     * invalid target rather than holding {@code MOVE|LOOK} on a bird that will never arrive.
     * Dropping the engagement entirely (not just resetting the climb state and retrying the
     * identical route) lets native AI run for a while and gives the next acquisition scan a chance
     * to re-approach from wherever the bird ends up, which may no longer be wedged against the same
     * obstacle. Adapted from {@code NaturalistVultureCorpseGoal#abandonStuckApproach()}; this
     * species' equivalent of "give up" sets {@link #phase} directly rather than through a phase
     * carrier (see this class's javadoc — Soul Vulture has no phase carrier).
     */
    private void abandonStuckApproach() {
        // Record WHAT was given up on before nulling it, or the acquisition scan re-picks the same
        // unreachable target next tick and the bird livelocks. See UNREACHABLE_TARGET_COOLDOWN.
        // A pure death-handoff approach (handoffPos set, corpse and circlingPlayer both still null)
        // has no entity UUID to suppress -- matches NaturalistVultureCorpseGoal's own copy, which
        // has the same characteristic for the same reason.
        unreachableTargetId = corpse != null ? corpse.getUUID()
                : circlingPlayer != null ? circlingPlayer.getUUID() : null;
        unreachableTargetCooldown = unreachableTargetId == null ? 0 : UNREACHABLE_TARGET_COOLDOWN;
        if (unreachableTargetId != null) {
            LOGGER.debug("[WhatRemains/Vulture] soul vulture {} gave up on unreachable target {}; ignoring it for {} ticks",
                    vulture.getId(), unreachableTargetId, UNREACHABLE_TARGET_COOLDOWN);
        }
        releaseLease();
        circlingPlayer = null;
        corpse = null;
        handoffPos = null;
        waitingForClear = false;
        setPhase(VulturePhase.IDLE);
    }

    private void measureCompletedOrbit(Vec3 anchor, double circleY, double radius) {
        double horizontal = horizontalDistance(vulture.position(), anchor);
        // Generous band on purpose: the move control chases a continuously moving orbit point and
        // always lags, and every tick outside the band discards accumulated orbit progress. Too
        // tight reads in-game as "never completes a circle, never descends".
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
        vulture.setFlying(true);
        if (!validateReservedCorpseForLanding()) return;
        if (handleFlushTrigger()) return;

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
        if (handleFlushTrigger()) return;

        perchSpot = calculatePerchSpot(corpse, slotIndex);
        vulture.getNavigation().stop();
        perchedTicks = 0;
        feedTicks = 0;
        setPhase(VulturePhase.PERCHED);
        pinToPerch();
        // Landed/non-landed boundary -- exactly one entry per episode; the PERCHED -> FEEDING
        // transition below calls tick() only, preserving the countdown across it.
        landedCallScheduler.enterLanded(vulture);
    }

    private void tickPerched() {
        if (!validatePinnedFeeder() || handleFlushTrigger()) return;
        pinToPerch();
        // Run AFTER the validation/flush check above, or a purr could resolve on the very tick a
        // flush/swoop/takeoff is also decided this tick.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.SOUL_VULTURE_PURR.get(),
                VultureConfig.SOUL_VULTURE_PURR_VOLUME.get().floatValue());
        perchedTicks++;
        if (perchedTicks >= PERCH_SETTLE_TICKS) {
            feedTicks = 0;
            setPhase(VulturePhase.FEEDING);
        }
    }

    private void tickFeeding() {
        if (!validatePinnedFeeder() || handleFlushTrigger()) return;
        pinToPerch();
        // See tickPerched()'s comment -- same "after validation" placement applies here.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.SOUL_VULTURE_PURR.get(),
                VultureConfig.SOUL_VULTURE_PURR_VOLUME.get().floatValue());
        feedTicks++;
        if (feedTicks < VultureConfig.FEED_CYCLE_TICKS.get()) return;
        feedTicks = 0;
        runFeedingCycle();
    }

    /** Reservation membership is the decay effect; corpse methods own their single chance rolls. */
    private void runFeedingCycle() {
        if (!validateCycleEffect()) return; // decay-credit validation

        // Redundant with the call immediately above ON PURPOSE, not a copy/paste mistake: that call
        // gates the implicit decay-credit effect (the held reservation itself), this one separately
        // gates the food-consumption effect below, matching
        // NaturalistVultureCorpseGoal#runFeedingCycle's identical shape and javadoc -- each
        // independently mutating effect gets its own revalidation rather than sharing one, even
        // though nothing runs between these two particular calls that could change the result.
        if (!validateCycleEffect()) return;
        if (corpse.canConsumeMoreFood()) {
            corpse.consumeCarrionFood();
        }

        if (!validateCycleEffect()) return;
        corpse.dropVultureGore();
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

    /**
     * Soul tolerates the configured close radius. A player crossing it gets at most one defence
     * dive per configured cooldown; menu-only or cooldown-blocked flushes take off normally.
     */
    private boolean handleFlushTrigger() {
        if (corpse == null) return false;
        // Activity-gated: only a player actually DISTURBING the corpse -- sustained, speed- and
        // direction-qualified movement, not bare presence or a crouching/motionless onlooker --
        // flushes a settled vulture (and so earns a defence swoop). An open corpse menu still
        // flushes unconditionally -- that is about protecting the container mid-browse, not being
        // startled. See NaturalistVultureCorpseGoal#updateDisturbanceTracking for the mechanism.
        Player threat = scanForDisturbance(VultureConfig.SOUL_FLUSH_RADIUS.get());
        boolean menuOpen = corpse.hasOpenCorpseMenu();
        if (!menuOpen && threat == null) return false;

        waitingForClear = true;
        clearTicks = 0;
        if (threat != null
                && vulture.tickCount >= nextSwoopAllowedTick
                && VultureConfig.SOUL_SWOOP_DAMAGE.get() > 0.0D) {
            beginDefenceSwoop(threat);
        } else {
            beginTakeoff(true, false);
        }
        return true;
    }

    private void beginDefenceSwoop(Player threat) {
        releaseLease();
        vulture.getNavigation().stop();
        // A second, separate path (besides beginTakeoff()) out of a landed PERCHED/FEEDING phase
        // -- idempotent, so this is safe even though beginTakeoff() below is not also called here.
        landedCallScheduler.exitLanded(vulture);
        swoopTarget = threat;
        swoopTicks = 0;
        setPhase(VulturePhase.TAKEOFF);
        vulture.setFlying(true);
        vulture.setTackling(true);
    }

    private void tickDefenceSwoop() {
        Player target = swoopTarget;
        if (corpse == null || !corpse.isAlive() || corpse.isRemoved()
                || !CorpseVultureAccessibility.isCircleable(corpse)) {
            beginTakeoff(false, true);
            return;
        }
        double swoopLeash = Math.min(
                VultureConfig.getEffectiveClearAreaRadius(),
                VultureConfig.getEffectiveCorpseDetectRange());
        if (target == null
                || !isLivePhysicalPlayer(target)
                || target.distanceToSqr(corpse) > swoopLeash * swoopLeash
                || swoopTicks++ >= SWOOP_TIMEOUT_TICKS) {
            // The defence bite may not be kited into becoming a generic chase. Returning here
            // preserves the core flush promise: the Soul Vulture remains corpse-engaged.
            finishDefenceSwoop();
            return;
        }

        vulture.setFlying(true);
        vulture.setTackling(true);
        vulture.getMoveControl().setWantedPosition(
                target.getX(), target.getY() + target.getEyeHeight(), target.getZ(), SWOOP_SPEED);
        vulture.getLookControl().setLookAt(target, 30.0F, 30.0F);

        if (vulture.getBoundingBox().inflate(SWOOP_CONTACT_INFLATION)
                .intersects(target.getBoundingBox())) {
            // Mark the attempt complete even if another mod cancels damage: this is one defence
            // bite, never a per-tick damage loop against an invulnerable/creative player.
            target.hurt(vulture.damageSources().mobAttack(vulture),
                    VultureConfig.SOUL_SWOOP_DAMAGE.get().floatValue());
            nextSwoopAllowedTick = (long) vulture.tickCount
                    + VultureConfig.SOUL_SWOOP_COOLDOWN_TICKS.get();
            finishDefenceSwoop();
        }
    }

    private void finishDefenceSwoop() {
        swoopTarget = null;
        swoopTicks = 0;
        vulture.setTackling(false);
        vulture.setFlying(true);
        resetOrbitProgress();
        setPhase(VulturePhase.CIRCLING);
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
        vulture.setFlying(true);
        vulture.setTackling(false);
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
        if (takeoffTicks < TAKEOFF_TICKS) return;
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
        vulture.setFlying(true);
    }

    private void beginTakeoff(boolean requireClear, boolean abandonCorpse) {
        Vec3 anchor = corpse == null ? vulture.position() : corpse.position();
        releaseLease();
        // Idempotent: no-ops if this takeoff is departing DESCENDING/CIRCLING rather than a
        // genuinely landed phase, since enterLanded() was never called for those.
        landedCallScheduler.exitLanded(vulture);
        if (requireClear) {
            waitingForClear = true;
            clearTicks = 0;
        }
        swoopTarget = null;
        swoopTicks = 0;
        abandonAfterTakeoff = abandonCorpse;
        takeoffTicks = 0;
        takeoffTarget = new Vec3(anchor.x,
                anchor.y + VultureConfig.CIRCLE_ALTITUDE.get(), anchor.z);
        vulture.getNavigation().stop();
        vulture.setTackling(false);
        vulture.setFlying(true);
        setPhase(VulturePhase.TAKEOFF);
    }

    /**
     * Sole direct position write. Clearing an ambient native target here is required for AM's own
     * outer tick not to force FLYING=true immediately after this goal selected the grounded pose.
     */
    private void pinToPerch() {
        if (perchSpot == null || corpse == null) return;
        vulture.setTarget(null);
        vulture.setTackling(false);
        vulture.setFlying(false);
        vulture.setPos(perchSpot.x, perchSpot.y, perchSpot.z);
        vulture.setDeltaMovement(Vec3.ZERO);
        vulture.getLookControl().setLookAt(corpse.getX(), corpse.getY(), corpse.getZ());
    }

    private Vec3 calculatePerchSpot(CorpseEntity target, int slotIndex) {
        Vec3 base = leaseCorpsePos == null ? target.position() : leaseCorpsePos;
        double radius = Math.max(target.getBbWidth() * 0.65D, vulture.getBbWidth() * 0.6D);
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
                        // Same suppression as isCircleableCorpse: without it this scan keeps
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

    /** Cached Level#getNearestPlayer scan shared by flush and clear-area checks. */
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
     * approach rather than measurement noise. Not config-exposed: unlike
     * {@code VultureConfig#DISTURBANCE_MOVE_THRESHOLD} this is a noise filter on the derived
     * distance-delta, not a gameplay tuning knob.
     */
    private static final double DISTURB_APPROACH_EPSILON = 0.02D;

    /** Ticks between repeats of an unchanged descent-blocked reason. */
    private static final int DESCENT_LOG_INTERVAL = 40;

    /**
     * Recomputes whether the nearest player is actively DISTURBING the corpse rather than merely
     * standing near it. See {@code NaturalistVultureCorpseGoal#updateDisturbanceTracking} for the
     * full mechanism (speed discrimination, approach-direction, proximity-scaled requirement bands
     * against this species' own {@code VultureConfig#SOUL_FLUSH_RADIUS}, and multi-tick hysteresis)
     * and the defect history it replaces: treating bare proximity, or any single qualifying tick,
     * as a blocker meant a player who simply stood and watched — or a moment of drift/jitter —
     * could permanently prevent descent or flush a settled bird.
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
            double flushRadius = VultureConfig.SOUL_FLUSH_RADIUS.get();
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
                // approach should register.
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
     * Activity-gated counterpart of {@link #scanForThreat(double)}; performs no scan of its own.
     * Used for blocking a descent and for flushing a landed bird. {@code updateClearAreaState}
     * keeps the raw proximity scan — once flushed, the player must physically leave.
     */
    @Nullable
    private Player scanForDisturbance(double range) {
        if (!disturbanceActive || disturbanceTracked == null || corpse == null) {
            return null;
        }
        return disturbanceTracked.distanceToSqr(corpse) <= range * range ? disturbanceTracked : null;
    }

    /**
     * Explains at DEBUG why a circling vulture did not descend this tick — "it circles but never
     * lands" has several indistinguishable causes in-game. Throttled per reason.
     */
    private void logDescentBlocked(String reason) {
        if (!LOGGER.isDebugEnabled()) return;
        boolean changed = !reason.equals(lastDescentBlockReason);
        if (!changed && descentLogCooldown-- > 0) return;
        descentLogCooldown = DESCENT_LOG_INTERVAL;
        lastDescentBlockReason = reason;
        LOGGER.debug("[WhatRemains/Vulture] soul vulture {} circling corpse {} but not descending: {}",
                vulture.getId(), corpse == null ? -1 : corpse.getId(), reason);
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
     * The sole transition writer for {@link #phase}. Unlike
     * {@code NaturalistVultureCorpseGoal#setPhase}, there is no phase carrier to push a synced
     * ordinal into — Soul Vulture has no phase carrier and no client animation channel of its own
     * (see this class's javadoc) — so this method's only two jobs are (a) apply the transition and
     * (b) fire the LB-06 §4.3 / D4 vulture-landing fly scatter exactly once per landing episode.
     *
     * <p>{@code changed} gates the scatter call so it fires only on the actual edge INTO
     * {@link VulturePhase#PERCHED}, never on every tick this goal happens to still be in that
     * phase (which it never re-enters via this method anyway, but the guard makes that invariant
     * explicit rather than incidental). Firing every tick would mean a fled fly could never
     * successfully return and re-land while this vulture keeps feeding — directly contradicting
     * D4's "flies return and re-land normally even with the vulture still perched." See
     * {@link VultureLandingScatter}'s own javadoc for why the call needs no Alex's-Mobs presence
     * check of its own: it is a no-op by construction whenever Alex's Mobs isn't installed.
     *
     * <p>Every direct {@code phase = VulturePhase.X} write in this class prior to LB-06 was
     * converted to call this method instead. The conversion is purely mechanical — every one of
     * those sites was a bare assignment statement with no other work folded into it — so no
     * control flow changed as a result.
     */
    private void setPhase(VulturePhase next) {
        boolean changed = phase != next;
        phase = next;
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
