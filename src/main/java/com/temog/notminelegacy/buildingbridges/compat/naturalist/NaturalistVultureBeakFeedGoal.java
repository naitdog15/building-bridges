package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.VultureLandedCallScheduler;
import com.temog.notminelegacy.buildingbridges.compat.VulturePhase;
import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * Plan (c): once a Naturalist vulture is back in native flight/wander AI while still carrying real
 * food in its beak — which only happens after {@link NaturalistVultureCorpseGoal} deliberately
 * escalates an interrupted perched-eating engagement into a real abandon (plan (b), see that
 * class's {@code beginTakeoff} javadoc) — this small goal takes over just long enough to bring the
 * bird down somewhere, finish the meal, and take off again, then steps aside for good.
 *
 * <p><b>Why a separate goal instead of folding this into the corpse goal.</b>
 * {@link NaturalistVultureCorpseGoal}'s own javadoc argues hard for one goal owning the entire
 * corpse state machine, because splitting THAT machine previously recreated selector-arbitration
 * and stop/start state-loss bugs during playtesting. This is a materially different situation: by
 * the time this goal's precondition (real food in the beak, no retained corpse engagement) can
 * ever be true, the corpse goal has ALREADY fully disengaged — {@code corpse}, {@code
 * circlingPlayer} and {@code handoffPos} are all null, there is no shared lease, orbit counter, or
 * disturbance-tracking state left to arbitrate over. This goal is a small, self-contained "carry a
 * temporary payload to the ground and resume" behaviour with nothing left to lose by living in its
 * own class, and {@link NaturalistVultureCorpseGoal#canUse()} already declines to start a fresh
 * engagement while this goal's precondition holds (see its {@code hasCarriedFood} check), so the
 * two goals can never contend for the bird.
 *
 * <p><b>Re-acquisition needs no second path.</b> Once this goal finishes and the mainhand is empty
 * again, it simply stops — it does not remember or return to whatever corpse the bird left. The
 * corpse goal's own acquisition scan ({@code findNearestCircleableCorpse}) naturally rediscovers
 * the same corpse (or a different one) on its very next un-suppressed scan if it is still
 * circleable and in range, exactly as the plan's clarification asks ("if the corpse is safe to
 * return to, it reinit / circles after food consume") — no stale state blocks this: the abandon
 * path never touches {@code unreachableTargetId}/{@code unreachableTargetCooldown} (that
 * suppression is reserved for {@code abandonStuckApproach()}'s unrelated long-approach-stuck case),
 * and {@code acquireCorpse()} unconditionally resets {@code waitingForClear} the moment a fresh
 * engagement begins.
 *
 * <p><b>Priority 2.</b> Must sit strictly ABOVE (numerically below) Naturalist's native {@code
 * HighAltitudeFlyingWanderGoal} (priority 3, {@code MOVE} flag, no gating on held items at all) so
 * this goal reliably preempts ordinary wandering the instant food is in the beak — a tie only
 * guarantees preemption of an ALREADY-RUNNING goal when strictly lower, per vanilla {@code
 * WrappedGoal#canBeReplacedBy}. It does not need to preempt {@code FloatGoal} (0, {@code JUMP} flag
 * only — never contends for {@code MOVE}/{@code LOOK}), {@code VultureAttackGoal} (1) or {@code
 * VultureSearchForFoodGoal} (2), because both of those already refuse to run whenever the
 * vulture's mainhand is non-empty (native preconditions on Naturalist's own goal classes) — exactly
 * the condition that makes THIS goal want to run in the first place. Priority 2 therefore ties
 * harmlessly with {@code VultureSearchForFoodGoal} (their preconditions on the same mainhand slot
 * are mutually exclusive, so the two can never both want to run at once) while still strictly
 * outranking wandering. Never goes anywhere near {@link NaturalistVultureCorpseGoal}'s -1 — that
 * goal always wins outright whenever it wants to run, so this goal only ever gets a turn once the
 * corpse goal has genuinely stepped aside.
 */
public class NaturalistVultureBeakFeedGoal extends Goal {

    private enum Stage { DESCEND, EATING, TAKEOFF }

    /** Mirrors {@code NaturalistVultureCorpseGoal}'s own descent-hop speed for a consistent feel. */
    private static final double DESCEND_SPEED = 1.0D;
    /** How far below the bird's current position to search for solid ground to land on. */
    private static final int LANDING_SEARCH_BLOCKS = 24;
    /**
     * Stuck-recovery backstop for the descent leg — deliberately much shorter than {@code
     * NaturalistVultureCorpseGoal#DESCENT_TIMEOUT_TICKS} (200): that goal's descent covers a real
     * approach distance, while this one's landing spot is searched directly below the bird's
     * current position, so a stuck descent here is a geometry problem (an overhang, a thin gap),
     * not a distance problem, and does not need nearly as long before giving up. On timeout the
     * bird is simply pinned in place rather than left circling forever — "land (anywhere)" is
     * explicitly permissive.
     */
    private static final int DESCEND_TIMEOUT_TICKS = 100;
    private static final double LANDING_DISTANCE_SQ = 1.25D * 1.25D;
    /** Mirrors {@code NaturalistVultureCorpseGoal#TAKEOFF_ANIMATION_TICKS} — Naturalist's authored
     *  one-shot takeoff clip is 0.7s. */
    private static final int TAKEOFF_ANIMATION_TICKS = 14;

    private final Vulture vulture;
    private final INaturalistVultureFeeder phaseCarrier;
    /**
     * A completely separate landed episode from {@code NaturalistVultureCorpseGoal}'s own -- this
     * is the "coverage bug" the plan calls out: Naturalist's landed EATING can also happen here,
     * after the corpse goal has already fully disengaged, so it needs its own scheduler instance
     * rather than assuming the corpse goal's own tracking already covers every landed case.
     */
    private final VultureLandedCallScheduler landedCallScheduler = new VultureLandedCallScheduler();

    private Stage stage = Stage.DESCEND;
    @Nullable
    private Vec3 landingSpot;
    /** Exact point held during {@link Stage#EATING} — see {@link #beginEating()}. */
    @Nullable
    private Vec3 restPosition;
    @Nullable
    private Vec3 takeoffTarget;
    private int stageTicks;
    private boolean finished;

    public NaturalistVultureBeakFeedGoal(Vulture vulture) {
        this.vulture = vulture;
        this.phaseCarrier = (INaturalistVultureFeeder) vulture;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return canRun() && NaturalistVultureBeakFood.hasCarriedFood(vulture);
    }

    /**
     * Deliberately does NOT re-check {@code hasCarriedFood} once started — {@link #finishBeakFood}
     * (via {@link #tickEating}) clears the mainhand the instant the meal is done, and re-checking
     * here would stop this goal mid-{@link Stage#TAKEOFF}, before the climb animation ever gets a
     * chance to play. {@link #finished} is the sole "I am genuinely done" signal, only set once
     * {@link Stage#TAKEOFF} itself completes.
     */
    @Override
    public boolean canContinueToUse() {
        return canRun() && !finished;
    }

    private boolean canRun() {
        return VultureConfig.bridgeEnabled() && vulture.isAlive() && !vulture.isRemoved() && !vulture.level().isClientSide;
    }

    /**
     * Mirrors {@code NaturalistVultureCorpseGoal#isVultureInLiquid()} and exists for the same
     * reason its caller there does: a direct positional pin ({@code setPos} + zeroed velocity every
     * tick) physically defeats {@code FloatGoal}, even though FloatGoal's {@code JUMP} flag does
     * not conflict with this goal's {@code MOVE|LOOK}. FloatGoal can set all the upward motion it
     * likes; this goal overwrites the position immediately afterwards. So contact with a liquid
     * must abort the pin outright rather than being something the bird is expected to swim out of.
     *
     * <p>{@link #findLandingSpot()} already refuses to pick a spot in a fluid, but that is a
     * one-shot check made at {@code start()}: the world can change underneath a landed bird (a
     * bucket emptied, a water/lava flow arriving, a piston pushing a source block) during the eat
     * window, and the hover fallback holds a position that was never ground-validated at all.
     */
    private boolean isVultureInLiquid() {
        return vulture.isInWaterOrBubble() || vulture.isInLava();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        finished = false;
        stage = Stage.DESCEND;
        stageTicks = 0;
        landingSpot = findLandingSpot();
        phaseCarrier.buildingbridges$setVulturePhase(VulturePhase.DESCENDING.ordinal());
    }

    @Override
    public void stop() {
        vulture.getNavigation().stop();
        // Idempotent safety net, matching NaturalistVultureCorpseGoal#stop()'s own pattern.
        landedCallScheduler.exitLanded(vulture);
        phaseCarrier.buildingbridges$setVulturePhase(VulturePhase.IDLE.ordinal());
    }

    @Override
    public void tick() {
        // Checked before any stage runs, so neither the descent's arrival snap nor the eating pin
        // can hold the bird in a liquid for even one tick. Climbing out keeps the food in the beak,
        // so canUse() simply re-runs this goal once the bird is clear and it retries elsewhere.
        if (isVultureInLiquid() && stage != Stage.TAKEOFF) {
            beginTakeoff();
            return;
        }
        switch (stage) {
            case DESCEND -> tickDescend();
            case EATING -> tickEating();
            case TAKEOFF -> tickTakeoff();
        }
    }

    private void tickDescend() {
        // Belt-and-braces: keep the native auto-eat clock pinned at 0 for the whole descent leg
        // too, not just at the moment of placement -- see NaturalistVultureBeakFood's own javadoc.
        // An unusually long search-and-fly-to-a-landing-spot delay must never let Vulture's own
        // aiStep() silently devour this stack before this goal ever reaches EATING.
        NaturalistVultureBeakFood.resetEatClock(vulture);

        Vec3 target = landingSpot;
        if (target == null) {
            // No ground found within range (open water, a chasm, the void...) -- eat hovering in
            // place rather than block the whole mechanic on finding a landing spot.
            beginEating();
            return;
        }

        stageTicks++;
        if (vulture.distanceToSqr(target) <= LANDING_DISTANCE_SQ || stageTicks > DESCEND_TIMEOUT_TICKS) {
            vulture.setPos(target.x, target.y, target.z);
            vulture.setDeltaMovement(Vec3.ZERO);
            beginEating();
            return;
        }
        vulture.getMoveControl().setWantedPosition(target.x, target.y, target.z, DESCEND_SPEED);
        vulture.getLookControl().setLookAt(target.x, target.y, target.z);
    }

    /**
     * Captures the exact point to hold for the whole {@link Stage#EATING} window — the found
     * ground spot, or (no ground found in range) the bird's own current position, so the "hover
     * and eat" fallback holds altitude exactly rather than slowly sinking under gravity. See
     * {@link #tickEating()}, which mirrors {@code NaturalistVultureCorpseGoal#pinToPerch()}'s own
     * "re-set the absolute position every tick" idiom for exactly this reason — merely zeroing
     * velocity each tick does not undo the small gravity-driven position drift that already
     * happened earlier in the same tick, so position alone (not just velocity) must be pinned.
     */
    private void beginEating() {
        stage = Stage.EATING;
        stageTicks = 0;
        restPosition = landingSpot != null ? landingSpot : vulture.position();
        phaseCarrier.buildingbridges$setVulturePhase(VulturePhase.EATING.ordinal());
        // Landed/non-landed boundary for THIS episode -- entirely separate from
        // NaturalistVultureCorpseGoal's own countdown, see this class's own field javadoc.
        landedCallScheduler.enterLanded(vulture);
    }

    private void tickEating() {
        if (restPosition != null) {
            vulture.setPos(restPosition.x, restPosition.y, restPosition.z);
        }
        vulture.setDeltaMovement(Vec3.ZERO);
        // The liquid-interrupt check in tick() already ran (and would have taken the
        // beginTakeoff() branch instead of reaching this method) before this is invoked, so this
        // is already "after validation" for the one interrupt this stage can have.
        landedCallScheduler.tick(vulture, VariantSoundRegistry.VULTURE_PURR.get(),
                VultureConfig.VULTURE_PURR_VOLUME.get().floatValue());
        stageTicks++;
        if (stageTicks < VultureConfig.BEAK_FOOD_EAT_TICKS.get()) {
            return;
        }
        NaturalistVultureBeakFood.finishBeakFood(vulture);
        beginTakeoff();
    }

    private void beginTakeoff() {
        stage = Stage.TAKEOFF;
        stageTicks = 0;
        takeoffTarget = new Vec3(vulture.getX(),
                vulture.getY() + VultureConfig.CIRCLE_ALTITUDE.get(), vulture.getZ());
        phaseCarrier.buildingbridges$setVulturePhase(VulturePhase.TAKEOFF.ordinal());
        // Idempotent -- no-ops if this takeoff is departing DESCEND (never landed this episode).
        landedCallScheduler.exitLanded(vulture);
    }

    private void tickTakeoff() {
        Vec3 target = takeoffTarget;
        if (target != null) {
            vulture.getMoveControl().setWantedPosition(target.x, target.y, target.z, DESCEND_SPEED);
            vulture.getLookControl().setLookAt(target.x, target.y, target.z);
        }
        stageTicks++;
        if (stageTicks >= TAKEOFF_ANIMATION_TICKS) {
            // Done -- the next canUse()/canContinueToUse() check (this goal is finished; the corpse
            // goal's own hasCarriedFood() gate now sees an empty hand) lets native flight/wander AI
            // and NaturalistVultureCorpseGoal's own acquisition scan resume completely on their own.
            finished = true;
        }
    }

    /**
     * Searches straight down from the bird's current position for the first open air cell resting
     * on solid ground, within {@link #LANDING_SEARCH_BLOCKS}. Deliberately permissive (any
     * non-full-block collision shape counts as "open," matching the corpse goal's own
     * {@code CorpseVultureAccessibility#hasOpenFaceNearby} spirit) — this is "land anywhere," not a
     * search for an ideal perch.
     *
     * @return the landing point, or {@code null} when no ground is found in range (over open water,
     *         a chasm, the void, ...) — callers fall back to eating hovering in place.
     */
    @Nullable
    private Vec3 findLandingSpot() {
        Level level = vulture.level();
        BlockPos.MutableBlockPos cursor = vulture.blockPosition().mutable();
        int startY = cursor.getY();
        int minY = Math.max(level.getMinBuildHeight(), startY - LANDING_SEARCH_BLOCKS);

        for (int y = startY; y >= minY; y--) {
            cursor.setY(y);
            BlockPos below = cursor.below();
            BlockState belowState = level.getBlockState(below);
            BlockState hereState = level.getBlockState(cursor);
            // The fluid checks are NOT redundant with the collision-shape check: water and lava
            // both have an EMPTY collision shape, so a bare "here is walkable, below is solid"
            // test happily returns a spot inside a pond or a lava lake -- the bird would then be
            // position-pinned there for the whole eat window (see tickEating). Both the landing
            // block and the one above it must be dry, because the bird's hitbox occupies both.
            if (belowState.isCollisionShapeFullBlock(level, below)
                    && hereState.getCollisionShape(level, cursor).isEmpty()
                    && hereState.getFluidState().isEmpty()
                    && level.getBlockState(cursor.above()).getFluidState().isEmpty()
                    && belowState.getFluidState().isEmpty()) {
                return Vec3.atBottomCenterOf(cursor);
            }
        }
        return null;
    }
}
