package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.temog.notminelegacy.buildingbridges.config.CrowConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * One whole-episode goal for Alex's Mobs' {@code alexsmobs:crow}: notice a nearby
 * {@code whatremains:corpse}, fly to it, land, steal one crow-edible item from it, and then flee
 * -- either because that theft just resolved (successfully or not) or because a player/vulture
 * got too close first. LB-07 (base plan §5.1/§5.2/§5.4, amended by F3 and R2-4/R2-5).
 *
 * <p>{@code whatremains} is a first-party module bundled in this same jar (not an optional
 * external mod), so this imports {@link CorpseEntity} directly -- the exact precedent
 * {@link AMFlyCorpseAttractionGoal} already sets for the fly bridge. Only {@code alexsmobs}
 * needs a mod-presence gate, applied at the wiring site ({@code WhatRemainsCrowCorpseEvents}),
 * not here.
 *
 * <p><b>D5 -- attract only, never spawn.</b> This goal only ever looks for a crow that already
 * exists in the world and steers it toward a corpse found on its own periodic scan
 * ({@link #findCorpse}); no code path anywhere in this class creates an {@code EntityCrow}.
 * Mirrors the vulture bridge's own "attract, don't summon" model.
 *
 * <p><b>F3 -- ONE goal, FLEE is an internal phase, not a second goal.</b> AM's own native
 * {@code EntityCrow.registerGoals()} already occupies goalSelector priority 5 with BOTH
 * {@code AIAvoidPumpkins} and {@code BreedGoal}, and this codebase's own
 * {@link AMCrowMobbingGoal} also sits at priority 5 ({@code AMEcosystemBehaviorEvents.java}).
 * A separate flee goal would therefore have to tie not one but potentially three other goals at
 * whatever priority it claimed -- exactly the arbitration bug
 * {@code WhatRemainsFlyCorpseEvents.onEntityJoin}'s own javadoc documents at length for the fly
 * side. Folding FLEE into this goal's own phase machine means ONE goal holds {@code MOVE} for
 * the whole episode (IDLE -&gt; APPROACH -&gt; LAND -&gt; STEAL -&gt; FLEE) and this goal's own
 * behaviours never arbitrate against each other at all. Precedent: {@link AMCrowMobbingGoal}
 * already models its own BREAK_OFF the same way, for the identical reason.
 *
 * <p><b>Priority 6 -- justified, not arbitrary (§5.1).</b> This goal is wired in at goalSelector
 * priority 6 by {@code WhatRemainsCrowCorpseEvents}. Verified against AM's own
 * {@code EntityCrow.registerGoals()}:
 * <ul>
 *   <li>Must NOT outrank {@code FloatGoal}(0, drowning recovery), {@code SitWhenOrderedToGoal}
 *   (1, owner command), {@code CrowAIMelee}(2, real combat), {@code CrowAIFollowOwner}(3), or
 *   {@code AIScatter}(4, native panic) -- every one of those needs to be able to cut this goal
 *   off outright, never the reverse.</li>
 *   <li><b>5 is unusable.</b> {@code AIAvoidPumpkins} AND {@code BreedGoal} (both native) AND
 *   this codebase's own {@link AMCrowMobbingGoal} already sit at 5 -- claiming it ourselves
 *   would tie three goals at once, the exact arbitration bug F3 above exists to avoid.</li>
 *   <li><b>7 is worse.</b> {@code AIWalkIdle} lives there and fires near-constantly (idle
 *   wander has no real gate keeping it from re-triggering), so a tie at 7 would starve this
 *   goal of ever actually winning arbitration.</li>
 *   <li><b>6 ties only {@code CrowAICircleCrops}</b> (AM's own crop-theft goal, which extends
 *   {@code MoveToBlockGoal} and holds {@code MOVE|JUMP}), and that goal needs
 *   {@code AMConfig.crowsStealCrops} PLUS a {@code #alexsmobs:crow_foodblocks} block within its
 *   own 32/8 search -- rarely satisfied out where a corpse happens to lie. Whichever of the two
 *   starts first keeps {@code MOVE} for as long as it runs; while {@code CrowAICircleCrops} is
 *   active this goal cannot start. This is <b>accepted, not overlooked</b> -- the least-bad
 *   integer available, chosen deliberately after checking every neighbour, not picked at
 *   random.</li>
 * </ul>
 *
 * <p><b>R2-4 -- {@code AIAvoidPumpkins} declares NO {@code Goal.Flag} at all</b> (verified: its
 * constructor sets {@code searchLength}/{@code verticalSearchRange} and never calls
 * {@code setFlags()}). Flag arbitration therefore cannot make it preempt this goal the way
 * {@code AIScatter} or {@code CrowAIMelee} can -- instead both goals would run simultaneously
 * and fight over the same {@code MoveControl} the instant a pumpkin scare and a corpse
 * engagement overlap. Priority alone cannot do this job here (unlike every other neighbour
 * above), so {@link #canContinueToUse()} explicitly bails whenever
 * {@code crow.fleePumpkinFlag != 0}, in every phase including FLEE -- see
 * {@link #yieldingToUnflaggedNativeGoal()}. The identical reasoning covers AM's own
 * {@code AITargetItems} (a TARGET-selector goal that drives {@code MoveControl} directly from
 * its own {@code tick()}, entirely outside {@code goalSelector} flag arbitration) via
 * {@code crow.aiItemFlag} -- AM's own native goals (e.g. {@code AIWalkIdle}) bail on that exact
 * flag for the same reason.
 *
 * <p><b>R2-5 -- a still-valid corpse survives preemption.</b> When {@code AIScatter}(4) or
 * {@link AMCrowMobbingGoal}(5) preempts this goal, {@code GoalSelector} calls {@link #stop()}
 * regardless of this goal's own {@code canContinueToUse()} result. {@link #stop()} mirrors
 * {@link AMFlyCorpseAttractionGoal#stop()}: it only discards {@link #corpse} (and the
 * {@code maxCrowsPerCorpse} presence-cap slot it holds) when the corpse or an acquisition gate
 * has genuinely gone bad -- a mere interruption changes nothing. Every acquisition gate from
 * {@link #canUse()} is re-checked verbatim in {@link #canContinueToUse()} (via
 * {@link #acquisitionGatesPass()}), not only at first acquisition, so a crow that gets tamed,
 * sat, or ridden mid-engagement drops out immediately rather than continuing in a state
 * {@link #canUse()} would never have allowed in the first place.
 *
 * <p><b>Movement.</b> Airborne movement is always {@code crow.setFlying(true)} +
 * {@code crow.getMoveControl().setWantedPosition(x, y, z, speed)}, exactly like every other
 * native and bridge flight goal on this entity -- see {@link AMCrowMobbingGoal}'s own javadoc
 * for why {@code navigation.moveTo(...)} while flying fights {@code DirectPathNavigator} and
 * produces visibly broken movement. {@code setFlying(false)} fires the instant the crow actually
 * reaches the ground in {@link #tickLand()}, exactly as AM's own {@code CrowAICircleCrops} does.
 *
 * <p><b>FLEE (§5.2, D7 -- pure proximity, no activity gate).</b> A still or crouching player
 * does NOT get a pass -- unlike {@link AMFlyCorpseFleeGoal}'s activity-gated design for flies,
 * mere proximity is enough here. Two independent triggers, both scoped to corpse-engaged crows
 * only (this must never become a blanket "crows flee all players" behaviour, which would break
 * AM's own taming flow):
 * <ul>
 *   <li><b>Player</b> -- {@link CrowConfig#PLAYER_FLEE_RADIUS} via
 *   {@code level.getNearestPlayer(..., EntitySelector.NO_CREATIVE_OR_SPECTATOR)}, checked
 *   unthrottled every tick (a native player-list scan, not an AABB entity query -- cheap enough
 *   that {@code AMSoulVultureCorpseGoal}/{@code NaturalistVultureCorpseGoal} both rely on it the
 *   same way every tick). <b>Layered ON TOP of, never replacing,</b> AM's own native
 *   {@code EntityCrow.AIScatter} (goalSelector 4), which already flees non-creative players --
 *   but verified in AM source, {@code AIScatter.getTargetDistance()} returns {@code 4D} and
 *   that value is never actually used: {@code getTargetableArea(double)} ignores its parameter
 *   entirely and always returns a hardcoded {@code new AABB(-2,-2,-2,2,2,2)}, further throttled
 *   by a 1-in-8 roll. So the native reaction only covers a 2-block bubble; this goal's
 *   {@link CrowConfig#PLAYER_FLEE_RADIUS} (8.0 default) widens that specifically for a
 *   corpse-engaged crow. <b>Do not delete either half as redundant with the other</b> -- they
 *   cover the same idea (a player scares a crow) at two different scopes that both keep
 *   running.</li>
 *   <li><b>Vulture</b> -- {@link CrowConfig#VULTURE_FLEE_RADIUS} via a throttled
 *   {@code getEntitiesOfClass(LivingEntity.class, ...)}, matched <b>by registry name</b>
 *   (private {@code "naturalist:vulture"} / {@code "alexsmobs:soul_vulture"}
 *   {@link ResourceLocation} literals compared against
 *   {@code ForgeRegistries.ENTITY_TYPES.getKey(e.getType())}) -- never an {@code instanceof}
 *   check against Naturalist's own {@code Vulture} class, since Alex's Mobs can be installed
 *   without Naturalist and that import would be a {@code NoClassDefFoundError} the moment this
 *   class loads (CLAUDE.md's module-dependency switchboard rule, preference #1). This half is
 *   <b>entirely new</b>, not a widening of anything native: verified in AM source/data,
 *   {@code #alexsmobs:scatters_crows} resolves to {@code #alexsmobs:neutral_land_animals}, whose
 *   members (polar_bear, bald_eagle, elephant, endergrade, grizzly_bear, gorilla, kangaroo,
 *   moose, raccoon, rattlesnake, snow_leopard, tiger, anteater, gelada_monkey, caiman) include
 *   neither {@code naturalist:vulture} nor {@code alexsmobs:soul_vulture}. Do NOT "fix" this by
 *   datapack-editing that tag to add a vulture -- it is documented upstream as "for big
 *   predators to target" and is read by other Alex's Mobs content well beyond this bridge.</li>
 * </ul>
 * Once triggered (by either threat, or by {@link #resolveTheft} concluding with no specific
 * pursuer), the destination is {@code crow.getBlockInViewAway(threatPos, 0)}, falling back to
 * {@code crow.getBlockGrounding(threatPos)} -- the exact pair {@code AIScatter} and
 * {@link AMCrowMobbingGoal}'s own BREAK_OFF phase both use. <b>Never</b>
 * {@code DefaultRandomPos}/{@code AvoidEntityGoal} -- see memory
 * {@code avoid_entity_goal_flying_mob_trap} and {@link AMFlyCorpseFleeGoal}'s own round-2
 * javadoc: both silently never fire for a flying mob whose navigation demands solid ground
 * directly under the candidate point. A crow that flees while holding a just-stolen item keeps
 * it -- nothing in {@link #tickFlee()} ever touches the mainhand slot.
 *
 * <p><b>Steal handoff (§5.4).</b> {@link #resolveTheft} calls
 * {@link CorpseEntity#consumeCrowStealItem()}. On a non-empty result it hand-replicates
 * {@code EntityCrow.onGetItem(ItemEntity)}'s own two-line effect -- drop whatever the crow is
 * already holding first via {@code spawnAtLocation}, then {@code setItemInHand} the stolen
 * stack -- rather than calling {@code onGetItem} itself, which wants an {@code ItemEntity} this
 * path never has (the stack comes straight out of the corpse's own container; no dropped item
 * entity is ever minted). {@code seedThrowerID} is deliberately left untouched: that field is
 * {@code onGetItem}'s own thrown-item taming path, and a corpse is not a player's throw.
 * <b>From there {@code EntityCrow.tick()}'s existing {@code heldItemTime} counter takes over
 * completely unmodified</b> -- it eats (and heals, since a wild crow is never at full health by
 * definition of {@code !isTame()}) once {@code heldItemTime > 60} for any
 * {@code isCrowEdible} stack. That IS this feature's "call their normal logic when stealing
 * these items" -- nothing further needs building here. (Note for future readers: that counter
 * only ever <i>eats</i> the held item in this feature's scope -- it never "deposits" or "drops"
 * it, since the deposit-to-item-frame branch only applies under {@code getCommand() == 3}, which
 * {@link #acquisitionGatesPass()} never lets this goal engage with in the first place.)
 *
 * <p><b>A failed steal still ends via FLEE (a deliberate reading, not spelled out verbatim in
 * the base plan).</b> §5.4 only describes the cooldown-and-flee ending for a <i>successful</i>
 * {@link CorpseEntity#consumeCrowStealItem()} call. This class routes an empty result through
 * the exact same {@link #enterFlee} path (with no specific pursuer) rather than inventing a
 * second, silent "just stop" exit: a real crow that finishes pecking at a body with nothing to
 * show for it still flies off rather than teleporting away mid-peck, and reusing one exit path
 * means one cooldown-arming site ({@link #stop()}) instead of two that could drift apart. It
 * also means a corpse with nothing left to steal (gamerule off, {@code hasOpenCorpseMenu()},
 * no matching tagged item) can't be re-attempted in an instant busy-loop -- see
 * {@link CrowConfig#STEAL_COOLDOWN_TICKS}'s own javadoc (R2-1) for why 200 ticks, not 1200.
 *
 * <p><b>Presence cap, not an item cap (D8, {@link CrowConfig#MAX_CROWS_PER_CORPSE}).</b>
 * {@link #countOtherCrowsEngaged} counts how many OTHER {@code EntityCrow} instances currently
 * hold a slot on the same corpse (APPROACH/LAND/STEAL only -- a FLEEING crow has already left
 * the body and frees its slot), by inspecting each candidate's own {@code goalSelector} for an
 * {@link AMCrowCorpseGoal} and reading its private {@code corpse}/{@code phase} fields directly
 * via {@link #occupiesCorpseSlot(CorpseEntity)} (legal Java: private is class-scoped, not
 * instance-scoped, so one instance may read another's private fields). <b>Finding 2 (R2
 * review):</b> this check is deliberately NOT gated on {@code WrappedGoal::isRunning} -- a crow
 * preempted by {@code AIScatter}(4) or {@link AMCrowMobbingGoal}(5) stops running for that tick
 * but, per R2-5 immediately below, still retains its slot-holding {@code corpse}; gating on
 * {@code isRunning} let a second crow claim that "freed" slot and made R2-5's retention buy
 * nothing. See {@link #countOtherCrowsEngaged}'s own javadoc for the full account. There is
 * deliberately no
 * separate cap on how many items a corpse can lose to theft overall -- D8 says mirror AM's own
 * native crop-theft contract, which has no such cap either, only its own re-trigger cooldown
 * (see {@link CrowConfig#STEAL_COOLDOWN_TICKS}'s javadoc for the corrected 200-tick provenance).
 */
public class AMCrowCorpseGoal extends Goal {

    /**
     * IDLE never actually appears in {@link #tick()}'s switch -- a {@link Goal}'s {@code tick()}
     * only runs while it is the active running goal, and {@link #start()} immediately advances
     * past IDLE into APPROACH the moment that happens. It exists purely as the at-rest value
     * between engagements (set by {@link #resetEngagement()}), completing the documented
     * IDLE -&gt; APPROACH -&gt; LAND -&gt; STEAL -&gt; FLEE lifecycle.
     */
    private enum Phase { IDLE, APPROACH, LAND, STEAL, FLEE }

    // ---- Registry-name literals (never import Naturalist's Vulture class) -------------------

    /** Mirrors Naturalist's own registry id for its vulture entity as a private literal rather
     *  than importing anything from Naturalist -- Alex's Mobs can be installed without
     *  Naturalist, and any such import would be a {@code NoClassDefFoundError} the moment this
     *  class loads (CLAUDE.md's module-dependency switchboard rule, preference #1). See the
     *  class javadoc's FLEE section for the source-verified fact that neither vulture appears
     *  in AM's own scatter tag, which is why this half of FLEE is entirely new behaviour. */
    private static final ResourceLocation NATURALIST_VULTURE_ID = new ResourceLocation("naturalist", "vulture");
    /** Mirrors Alex's Mobs' own registry id for its Soul Vulture. Also a private literal, for
     *  consistency with {@link #NATURALIST_VULTURE_ID} even though this class already imports
     *  other Alex's Mobs types ({@code EntityCrow}) -- the point of this one specifically is
     *  avoiding an import of Naturalist's class, which this literal makes unnecessary either
     *  way. */
    private static final ResourceLocation AM_SOUL_VULTURE_ID = new ResourceLocation("alexsmobs", "soul_vulture");

    // ---- Tuning constants ---------------------------------------------------------------------

    /** How often {@link #canUse()} re-scans for a corpse while idle -- the same 1-in-10 throttle
     *  idiom {@link AMCrowMobbingGoal} uses for its own idle acquisition scan; {@code canUse()}
     *  is otherwise re-evaluated every single tick while this goal isn't running. */
    private static final int ACQUISITION_SCAN_INTERVAL_TICKS = 10;

    /** How often the (real AABB-query) vulture half of the flee threat scan runs. Deliberately
     *  much tighter than {@link #ACQUISITION_SCAN_INTERVAL_TICKS} -- a fear response needs to
     *  feel snappy, and this is a per-corpse-engaged-crow cost, not a per-idle-crow one. The
     *  player half of the same scan is NOT throttled at all -- see
     *  {@link #checkForFleeTrigger()}. */
    private static final int FLEE_THREAT_SCAN_INTERVAL_TICKS = 5;

    /** Hover altitude above the corpse during APPROACH -- high enough to clear most low
     *  obstructions near a body on the ground without the crow needing to path around them. */
    private static final double APPROACH_HOVER_HEIGHT = 3.0D;

    /** Arrival tolerance for leaving APPROACH and dropping into LAND. */
    private static final double APPROACH_ARRIVE_DIST_SQ = 3.0D * 3.0D;

    /** Per-instance horizontal offset range from the corpse (chosen once in {@link #start()})
     *  so several crows engaging the same body spread out instead of stacking on one exact
     *  point -- the same purpose as {@link AMCrowMobbingGoal}'s own approachAngle/approachRadius
     *  pair, just scaled down for a much closer-range behaviour. */
    private static final double SPREAD_RADIUS_MIN = 0.5D;
    private static final double SPREAD_RADIUS_MAX = 1.5D;

    /** Escape hatch for LAND -- an unreachable landing spot (corpse over water, wedged against a
     *  ledge, etc.) must not circle a crow forever. Ticks, not seconds, to match this class's
     *  other timeouts; 100 ticks = 5s is generous for what should be a short final descent. */
    private static final int LAND_TIMEOUT_TICKS = 100;

    /** Finding 3 -- how close the crow must genuinely be to the corpse for STEAL to be allowed
     *  to resolve. Sized comfortably above {@link #SPREAD_RADIUS_MAX} (the largest corpse-
     *  relative offset a real landing point ever uses) so an actually-landed crow always passes,
     *  while still ruling out a crow that never made it to the body -- which, before this fix,
     *  the LAND timeout escape hatch would otherwise wave straight into a from-range theft. */
    private static final double STEAL_PROXIMITY_DIST_SQ = 3.0D * 3.0D;

    /** How far past {@link CrowConfig#CORPSE_DETECT_RANGE} an already-engaged crow is allowed to
     *  drift before {@link #canContinueToUse()} gives up on the corpse -- wider than the detect
     *  range itself so a corpse acquired at max range doesn't immediately fail this check the
     *  instant the goal starts. */
    private static final double GIVE_UP_RANGE_MULTIPLIER = 1.5D;

    /** Arrival tolerance for ending FLEE once {@link #fleeDestination} is reached. */
    private static final double FLEE_ARRIVE_DIST_SQ = 2.0D * 2.0D;

    /** Escape hatch for FLEE, mirroring {@link #LAND_TIMEOUT_TICKS}'s reasoning -- an
     *  unreachable flee point (blocked line of sight, no ground found nearby) must not strand
     *  the crow mid-panic forever. */
    private static final int FLEE_TIMEOUT_TICKS = 100;

    // ---- State ----------------------------------------------------------------------------

    private final EntityCrow crow;

    /** The corpse currently engaged, or {@code null}. Retained across a preempting
     *  {@link #stop()} per R2-5 -- see that method's own javadoc. */
    @Nullable
    private CorpseEntity corpse;

    private Phase phase = Phase.IDLE;
    private int ticksInPhase;

    /** Chosen once per engagement in {@link #start()}; see {@link #SPREAD_RADIUS_MIN}'s
     *  javadoc for why. */
    private double spreadAngle;
    private double spreadRadius;

    /** Non-null only while FLEE was triggered by a real threat (player or vulture); {@code null}
     *  when FLEE was entered because {@link #resolveTheft} concluded with nothing specific to
     *  run from. See {@link #tickFlee()} for how the flee-from point is derived in each case. */
    @Nullable
    private LivingEntity fleeFrom;

    /** The current flight target while fleeing; {@code null} both before the first tick of FLEE
     *  computes one and once it has been reached/timed out -- mirrors {@link AMCrowMobbingGoal}
     *  's own {@code breakOffTarget} idiom (see {@link #canContinueToUse()}'s FLEE branch). */
    @Nullable
    private Vec3 fleeDestination;

    /** Server-only re-engagement gate, compared against {@code crow.tickCount}
     *  ({@code AIAvoidPumpkins}'s own pattern, mirrored by {@link AMCrowMobbingGoal} too). Armed
     *  exactly once per completed FLEE episode in {@link #stop()} -- see that method's javadoc
     *  for why one knob covers both the post-theft ending and the scared-off ending. */
    private int cooldownUntil;

    public AMCrowCorpseGoal(EntityCrow crow) {
        this.crow = crow;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    // ---- Goal lifecycle ---------------------------------------------------------------------

    @Override
    public boolean canUse() {
        if (!CrowConfig.ENABLE_CORPSE_THEFT.get()) return false;
        if (crow.tickCount < cooldownUntil) return false;
        if (!acquisitionGatesPass()) return false;
        if (yieldingToUnflaggedNativeGoal()) return false;

        // Throttle -- canUse() is re-evaluated every tick while idle; an unthrottled
        // getEntitiesOfClass scan (a fresh findCorpse(), or even just the presence-cap recount
        // below) per idle crow per tick is real, avoidable cost (the same idiom
        // AMCrowMobbingGoal uses for its own idle scan).
        if (crow.tickCount % ACQUISITION_SCAN_INTERVAL_TICKS != 0) return false;

        if (!(crow.level() instanceof ServerLevel serverLevel)) return false;

        // R2-5 -- resume a still-valid retained corpse (kept across a preempting stop(), see
        // that method's own javadoc) instead of discarding it for a fresh scan that might land
        // on a different, less-progressed target.
        //
        // Round 3 (Direction 1) -- ALSO require withinGiveUpRange() here, not just
        // isAcquirableCorpse(). Without this, a crow dragged out past giveUpDistSq() by
        // AIScatter/AMCrowMobbingGoal (which stop() below now refuses to retain for exactly
        // this reason) could still resume on a retained `corpse` field that predates this fix
        // running, and canContinueToUse() would immediately reject it next tick anyway -- this
        // just refuses to resume it a tick early instead of starting and failing at once.
        CorpseEntity candidate = (corpse != null && isAcquirableCorpse(corpse) && withinGiveUpRange(corpse))
                ? corpse : findCorpse(serverLevel);
        if (candidate == null) {
            corpse = null;
            return false;
        }

        if (countOtherCrowsEngaged(serverLevel, candidate) >= CrowConfig.MAX_CROWS_PER_CORPSE.get()) {
            // Presence cap reached (D8) -- if this was our own retained corpse, give it up;
            // other crow(s) already fill every slot it would otherwise be resuming into.
            corpse = null;
            return false;
        }

        corpse = candidate;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        // R2-4 -- unconditional in every phase, FLEE included. See class javadoc's R2-4 section
        // and yieldingToUnflaggedNativeGoal()'s own comment.
        if (yieldingToUnflaggedNativeGoal()) return false;

        // Master switch is honoured in every phase, FLEE included, so disabling the bridge
        // ends corpse-specific fleeing within a tick (stop() cancels the issued path).
        if (!CrowConfig.ENABLE_CORPSE_THEFT.get()) return false;

        if (phase == Phase.FLEE) {
            // Deliberately NOT re-running acquisitionGatesPass() here -- by the time FLEE is
            // active the crow may already be holding the very item that would fail the
            // mainhand-empty gate below, and the threat that triggered this phase may itself BE
            // a getTarget() the acquisition gate would otherwise reject. "Continue" here means
            // only "still flying toward fleeDestination and haven't timed out" -- mirrors
            // AMCrowMobbingGoal's identical breakOffTarget idiom for its own BREAK_OFF phase.
            //
            // Residual 1 (R2 review) re-examination -- now that enterFlee() establishes
            // fleeDestination synchronously instead of leaving it null for tickFlee() to fill in
            // lazily, ticksInPhase is guaranteed to already be > 0 the next time this guard runs
            // (tick()'s trailing ticksInPhase++ always fires at least once between any enterFlee()
            // call and the following canContinueToUse() check), so in practice this now reduces
            // to "continue while fleeDestination != null". That still terminates correctly and
            // cannot loop forever: tickFlee() is the only thing that nulls fleeDestination again
            // once FLEE is running, and it does so unconditionally either on arrival
            // (FLEE_ARRIVE_DIST_SQ) or once ticksInPhase exceeds FLEE_TIMEOUT_TICKS -- the latter
            // fires regardless of whether the crow can ever physically reach fleeDestination.
            return !(fleeDestination == null && ticksInPhase > 0);
        }

        // Finding 5 -- re-checked here too, not only in canUse(). Forge configs are
        // hot-reloadable (see WhatRemainsConfig's own javadoc: "All values are hot-reloadable
        // via ModConfigEvent"), so a reload flipping this to false mid-episode is a real event,
        // not a hypothetical one -- without this, an already-in-flight APPROACH/LAND/STEAL
        // episode would sail straight through to a completed theft after the feature was just
        // turned off. Scoped to the non-FLEE branch: a crow already fleeing has either already
        // resolved its theft or given up, so there is nothing left for this toggle to prevent.
        if (!CrowConfig.ENABLE_CORPSE_THEFT.get()) return false;

        if (corpse == null || !isAcquirableCorpse(corpse)) return false;
        // R2-5 -- re-checked here, not only in canUse(), so a crow that gets tamed/sat/ridden/
        // etc. mid-engagement drops out immediately instead of continuing to approach/land/
        // steal in a state canUse() would never have allowed to start.
        if (!acquisitionGatesPass()) return false;
        return withinGiveUpRange(corpse);
    }

    @Override
    public void start() {
        phase = Phase.APPROACH;
        ticksInPhase = 0;
        fleeFrom = null;
        fleeDestination = null;
        spreadAngle = crow.getRandom().nextDouble() * Math.PI * 2.0D;
        spreadRadius = SPREAD_RADIUS_MIN + crow.getRandom().nextDouble() * (SPREAD_RADIUS_MAX - SPREAD_RADIUS_MIN);
        crow.setFlying(true);
    }

    @Override
    public void stop() {
        if (!CrowConfig.ENABLE_CORPSE_THEFT.get()) {
            crow.getNavigation().stop();
        }
        if (phase == Phase.FLEE) {
            // A flee episode has concluded -- either it reached fleeDestination / timed out on
            // its own (canContinueToUse()'s FLEE branch), or a strictly-higher-priority native
            // goal (AIScatter at 4, CrowAIMelee at 2, ...) force-preempted it mid-flight because
            // the SAME threat also tripped a native reaction. Either way this crow is done with
            // this corpse for a while: arm the single re-engagement cooldown here, covering BOTH
            // the post-theft ending (§5.4) and the scared-off ending (§5.2) in one place so the
            // two endings can never drift onto different timers -- CrowConfig deliberately has
            // one knob for this, not two.
            cooldownUntil = crow.tickCount + CrowConfig.STEAL_COOLDOWN_TICKS.get();
            resetEngagement();
            return;
        }

        // R2-5 -- retain a still-valid corpse across preemption by a higher-priority native
        // goal (AIScatter at 4, or AMCrowMobbingGoal at 5) exactly as AMFlyCorpseAttractionGoal
        // retains a still-valid corpse for flies. GoalSelector calls stop() on EVERY
        // interruption, not just a genuine loss of interest -- discarding the corpse
        // unconditionally here would throw away the maxCrowsPerCorpse presence-cap slot this
        // crow already holds and force a full fresh scan the instant control returns, even
        // though nothing about the engagement itself went bad. Every acquisition gate is
        // re-checked identically to canContinueToUse() so a crow that, say, got tamed or sat
        // down mid-preemption does NOT resume on the next canUse().
        //
        // Round 3 (Direction 1) -- ALSO require withinGiveUpRange() before retaining. Without
        // this, a crow whose preempting goal (AIScatter/AMCrowMobbingGoal) drags it out past
        // giveUpDistSq() before stop() runs would retain `corpse` indefinitely while
        // canContinueToUse() would already refuse to resume it and countOtherCrowsEngaged()
        // would already refuse to count it (see that method's javadoc) -- a slot silently held
        // by a crow that could never legally resume it. Give the slot up here instead, the same
        // instant it becomes true, rather than leaving it to rot in `corpse` unreachably.
        if (corpse == null || !isAcquirableCorpse(corpse) || !acquisitionGatesPass()
                || !withinGiveUpRange(corpse)) {
            resetEngagement();
        }
        // else: retain `corpse` as-is. start() re-initialises every other per-episode field
        // (phase, ticksInPhase, spreadAngle/spreadRadius) the moment this goal is chosen again,
        // so nothing further needs resetting here -- and flight state is left alone too, since
        // whichever higher-priority goal just preempted this one (AIScatter, AMCrowMobbingGoal)
        // drives crow.setFlying() itself.
    }

    private void resetEngagement() {
        corpse = null;
        fleeFrom = null;
        fleeDestination = null;
        phase = Phase.IDLE;
        ticksInPhase = 0;
        // Defensive parity with AMCrowMobbingGoal.stop(): only cut flight if already grounded,
        // never yank a still-airborne crow out of the sky mid-goal-handoff.
        if (crow.onGround()) {
            crow.setFlying(false);
        }
    }

    @Override
    public void tick() {
        if (phase != Phase.FLEE) {
            checkForFleeTrigger();
        }

        switch (phase) {
            case APPROACH -> tickApproach();
            case LAND -> tickLand();
            case STEAL -> tickSteal();
            case FLEE -> tickFlee();
            case IDLE -> { /* never actually reached -- see Phase's own javadoc */ }
        }
        ticksInPhase++;
    }

    // ---- Gates --------------------------------------------------------------------------------

    /**
     * The acquisition-only gate list from §5.1, copied from AM's own {@code CrowAICircleCrops}
     * plus the defensive extras {@link AMCrowMobbingGoal} already applies to itself
     * ({@code isSitting}/{@code isPassenger}/{@code isInLove}/{@code getCommand() == 1}) and the
     * mainhand-empty requirement a theft goal specifically needs (a crow already holding
     * something has nowhere to put a stolen item). Deliberately does NOT include
     * {@code fleePumpkinFlag}/{@code aiItemFlag} -- those two are checked separately and
     * unconditionally in every phase including FLEE by
     * {@link #yieldingToUnflaggedNativeGoal()} (R2-4), whereas every gate here is specifically
     * about whether this crow should be newly (or still) INTERESTED in a corpse, which no
     * longer applies once FLEE begins holding an already-stolen item. See
     * {@link #canContinueToUse()} for exactly where FLEE stops calling this.
     */
    private boolean acquisitionGatesPass() {
        if (crow.isBaby() || crow.isTame() || crow.isSitting() || crow.isPassenger() || crow.isInLove()) {
            return false;
        }
        if (crow.getCommand() == 1) return false;
        if (crow.getTarget() != null && crow.getTarget().isAlive()) return false;
        return crow.getMainHandItem().isEmpty();
    }

    /**
     * True when a native AM mechanic that declares no {@link Flag} at all (so priority
     * arbitration cannot arbitrate it) is currently fighting for {@code MoveControl} -- see the
     * class javadoc's R2-4 section. Checked unconditionally in every phase, FLEE included,
     * because both cases mean "this crow's attention/movement is being pulled by something our
     * own logic has no business overriding".
     */
    private boolean yieldingToUnflaggedNativeGoal() {
        // AIAvoidPumpkins (goalSelector 5) sets this while actively fleeing a nearby pumpkin/
        // AMTagRegistry.CROW_FEARS block, and its constructor never calls setFlags() at all --
        // priority 6 vs 5 means WE can never preempt IT, but nothing stops IT preempting US
        // either, since flag arbitration only ever compares declared flags. Left unchecked, both
        // goals would drive MoveControl in the same tick.
        if (crow.fleePumpkinFlag != 0) return true;
        // AITargetItems (targetSelector 1) drives MoveControl directly via its own tick() while
        // chasing a dropped ItemEntity, entirely outside goalSelector flag arbitration (target
        // selector and goal selector are independent GoalSelectors) -- AM's own native goals
        // (e.g. AIWalkIdle) bail on this exact flag for the identical reason.
        return crow.aiItemFlag;
    }

    private boolean isAcquirableCorpse(CorpseEntity candidate) {
        return candidate.isAlive() && candidate.level() == crow.level();
    }

    /**
     * Residual 2 (R2 review) -- the linear-distance form of {@link #giveUpDistSq()}, factored out
     * so {@link #countOtherCrowsEngaged} can size its own scan box off the SAME number instead of
     * a separately-typed-out multiplication that could silently drift out of step with it. A
     * preempted crow (see {@link #stop()}'s R2-5 retention) keeps its presence-cap slot for as
     * long as it stays within this range of the corpse, so the counting scan MUST cover at least
     * this range too -- narrower (e.g. the plain {@code CORPSE_DETECT_RANGE} this used to use)
     * lets a crow dragged outside the scan box by {@code AIScatter}/{@link AMCrowMobbingGoal}
     * preemption still hold the slot in its own {@link #corpse} field while vanishing from this
     * tally, letting a second crow claim the same slot -- exactly the accounting hole R2-5 was
     * meant to close. These two MUST stay in step by construction, not by convention: routing
     * both {@link #countOtherCrowsEngaged}'s scan radius and {@link #giveUpDistSq}'s retention
     * bound through this one method is what guarantees that.
     */
    private double giveUpRange() {
        return CrowConfig.CORPSE_DETECT_RANGE.get() * GIVE_UP_RANGE_MULTIPLIER;
    }

    private double giveUpDistSq() {
        double range = giveUpRange();
        return range * range;
    }

    /**
     * Round 3 -- the ONE retention test for "is {@code target} still close enough for THIS crow
     * to keep/resume its slot on it", shared verbatim by {@link #canContinueToUse()} (keep
     * going), {@link #stop()} (worth retaining across a preempting stop at all), and
     * {@link #canUse()} (worth resuming a retained corpse without a fresh scan). Before this fix
     * those three call sites could disagree -- {@code stop()} retained with no distance check at
     * all and {@code canUse()} resumed a retained corpse with no distance check at all, while only
     * {@code canContinueToUse()} actually enforced {@link #giveUpDistSq()} -- so a crow dragged
     * outside that bound by a preempting {@code AIScatter}/{@link AMCrowMobbingGoal} kept believing
     * it held a slot ({@code corpse} stayed non-null) that {@link #countOtherCrowsEngaged} had
     * already stopped counting (see that method's own distance filter, added in the same round).
     * Routing all three through this one method makes that impossible by construction: a slot is
     * held for exactly as long as this test says so, everywhere it is asked.
     */
    private boolean withinGiveUpRange(CorpseEntity target) {
        return crow.distanceToSqr(target) <= giveUpDistSq();
    }

    // ---- Acquisition scan -----------------------------------------------------------------

    @Nullable
    private CorpseEntity findCorpse(ServerLevel level) {
        double range = CrowConfig.CORPSE_DETECT_RANGE.get();
        AABB box = crow.getBoundingBox().inflate(range);
        List<CorpseEntity> candidates = level.getEntitiesOfClass(CorpseEntity.class, box, CorpseEntity::isAlive);

        CorpseEntity nearest = null;
        double nearestDistSq = range * range;
        for (CorpseEntity candidate : candidates) {
            double distSq = crow.distanceToSqr(candidate);
            if (distSq <= nearestDistSq) {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /**
     * How many OTHER crows currently hold a presence-cap slot (APPROACH/LAND/STEAL -- not FLEE,
     * which has already left the body) on {@code target}. Found by scanning nearby
     * {@code EntityCrow} instances and inspecting each one's own {@code goalSelector} for an
     * {@link AMCrowCorpseGoal} that {@link #occupiesCorpseSlot(CorpseEntity)} -- see class
     * javadoc's presence-cap section for why reading another instance's private fields directly
     * is both legal and the simplest way to answer this without inventing a new shared registry.
     *
     * <p><b>Finding 2 -- deliberately NOT filtered to {@code WrappedGoal::isRunning}.</b> R2-5's
     * whole point was that {@link #stop()} retains a still-valid {@link #corpse} across a
     * preempting stop() so the slot survives; a crow preempted by {@code AIScatter}(4) or
     * {@link AMCrowMobbingGoal}(5) is, for exactly that tick, not running yet still holding the
     * slot it retained. Filtering on {@code isRunning} silently discarded that slot the instant
     * a higher-priority native goal took over, so a second crow could claim the "freed" slot and
     * the original -- still holding a perfectly valid {@code corpse} -- would then discard its
     * own retained reference on resume (see {@link #canUse}'s presence-cap check) because it now
     * saw the corpse as full. Counting by {@link #occupiesCorpseSlot(CorpseEntity)} regardless of
     * running state fixes this: the slot is occupied for exactly as long as {@code corpse} is
     * retained, matching R2-5's own lifetime for that field precisely.
     *
     * <p><b>No double-counting risk.</b> {@code other != crow} already excludes this instance's
     * own goal from the scan, and {@code WhatRemainsCrowCorpseEvents} adds at most one
     * {@link AMCrowCorpseGoal} per crow ever (its own {@code noneMatch} guard before
     * {@code addGoal}), so each candidate crow can contribute at most one match here regardless.
     *
     * <p><b>A dead/removed crow's slot is not held forever</b> -- verified, not just assumed:
     * that guarantee comes from the {@code other.isAlive()} filter on the entity scan below, NOT
     * from anything clearing {@code corpse} on the dead crow's own goal instance (nothing does;
     * a removed entity is never ticked again, so {@link #stop()}/{@link #resetEngagement()} never
     * run for it either). A dead crow's {@code corpse} field can sit non-null forever, but it can
     * no longer be found by this method once {@code isAlive()} goes false, which is the only
     * thing that matters for the cap.
     *
     * <p><b>Round 3 (Direction 2) -- the AABB alone over-counts.</b> {@code target}'s inflated
     * bounding box is a CUBE, but {@link #withinGiveUpRange} (the actual retention test every
     * other call site uses) is a SPHERICAL {@code distanceToSqr <= giveUpDistSq()} bound. A crow
     * sitting diagonally near a corner of that cube can be inside the box yet outside the sphere
     * -- {@code canContinueToUse()} would already have given up on such a crow, but this scan
     * used to count it anyway. Fixed below by filtering the AABB's (correctly cheap) broad-phase
     * results down to the exact same spherical test, so the two are identical by construction
     * rather than merely similar.
     *
     * <p><b>Invariant (state this plainly, keep it true):</b> a crow occupies a slot for exactly
     * as long as it could still resume this corpse -- the count boundary and the retention
     * boundary are the same test, and must be changed together. Every future edit to either this
     * scan's distance filter or {@link #withinGiveUpRange} must change both, or this invariant
     * breaks again in one direction or the other.
     */
    private int countOtherCrowsEngaged(ServerLevel level, CorpseEntity target) {
        // Residual 2 (R2 review) -- widened from CrowConfig.CORPSE_DETECT_RANGE to giveUpRange()
        // for the AABB broad-phase, so it's at least as large as the exact bound below. Round 3
        // (Direction 2) added the trailing distanceToSqr filter, which is what actually enforces
        // the boundary -- the AABB alone is a cube and cannot express a spherical bound (see this
        // method's own javadoc). other.distanceToSqr(target), not crow.distanceToSqr(target):
        // this is asking whether OTHER holds a slot, which depends on OTHER's own distance from
        // the corpse, not on how far away the crow running this scan happens to be.
        List<EntityCrow> nearby = level.getEntitiesOfClass(EntityCrow.class,
                target.getBoundingBox().inflate(giveUpRange()),
                other -> other != crow && other.isAlive() && other.distanceToSqr(target) <= giveUpDistSq());

        int count = 0;
        for (EntityCrow other : nearby) {
            boolean engaged = other.goalSelector.getAvailableGoals().stream()
                    .map(WrappedGoal::getGoal)
                    .anyMatch(g -> g instanceof AMCrowCorpseGoal otherGoal
                            && otherGoal.occupiesCorpseSlot(target));
            if (engaged) count++;
        }
        return count;
    }

    /**
     * Finding 2's small accessor: true when THIS goal instance currently occupies a
     * presence-cap slot on {@code target}, independent of whether it is the goalSelector's
     * currently-running goal. Deliberately checks {@link #corpse} rather than
     * {@code WrappedGoal::isRunning} -- see {@link #countOtherCrowsEngaged} for why the two are
     * not equivalent once R2-5's retain-across-preemption behaviour is in play. {@code phase !=
     * FLEE} is still required: {@link #enterFlee} leaves {@link #corpse} set (it's read by
     * {@link #tickFlee}'s no-specific-threat fallback), so a still-running FLEE episode must not
     * itself be miscounted as occupying the corpse it has already left.
     */
    private boolean occupiesCorpseSlot(CorpseEntity target) {
        return corpse == target && phase != Phase.FLEE;
    }

    // ---- APPROACH / LAND / STEAL --------------------------------------------------------------

    private void tickApproach() {
        CorpseEntity target = corpse;
        if (target == null) {
            enterFlee(null);
            return;
        }
        crow.setFlying(true);
        Vec3 dest = hoverPointAbove(target);
        crow.getMoveControl().setWantedPosition(dest.x(), dest.y(), dest.z(), CrowConfig.APPROACH_SPEED.get());
        if (crow.distanceToSqr(dest) < APPROACH_ARRIVE_DIST_SQ) {
            enterPhase(Phase.LAND);
        }
    }

    private Vec3 hoverPointAbove(CorpseEntity target) {
        double x = target.getX() + spreadRadius * Math.sin(spreadAngle);
        double z = target.getZ() + spreadRadius * Math.cos(spreadAngle);
        return new Vec3(x, target.getY() + APPROACH_HOVER_HEIGHT, z);
    }

    private void tickLand() {
        CorpseEntity target = corpse;
        if (target == null) {
            enterFlee(null);
            return;
        }
        crow.setFlying(true);
        Vec3 dest = groundPointNear(target);
        crow.getMoveControl().setWantedPosition(dest.x(), dest.y(), dest.z(), CrowConfig.APPROACH_SPEED.get());

        if (crow.onGround()) {
            // Drop out of flight the instant the crow actually touches down -- never leave
            // setFlying(true) set once grounded, or the crow visibly hovers in place instead of
            // standing at the corpse for the STEAL dwell (exactly the CrowAICircleCrops idiom).
            crow.setFlying(false);
            enterPhase(Phase.STEAL);
            return;
        }
        if (ticksInPhase > LAND_TIMEOUT_TICKS) {
            // Finding 3 -- an unreachable landing spot must not strand the crow circling
            // forever, but the old fix here was WRONG: it proceeded to STEAL anyway on the
            // claim that consumeCrowStealItem() "only cares about the corpse's own state, not
            // the crow's exact position, so this costs nothing but the visual" -- that let a
            // crow blocked or displaced from its landing spot fall for the STEAL dwell and still
            // remove an item from up to the give-up radius away, contradicting LB-07's premise
            // that crows land AT the body and take from it. Give the episode up instead: fly
            // away empty-taloned via the same FLEE exit a failed steal already uses. Do NOT call
            // crow.setFlying(false) here -- the crow is still airborne (the onGround() check
            // above just failed), and tickFlee() takes over driving flight from here; only a
            // genuine touchdown is allowed to cut flight (see the onGround() branch above).
            enterFlee(null);
        }
    }

    private Vec3 groundPointNear(CorpseEntity target) {
        double x = target.getX() + spreadRadius * Math.sin(spreadAngle);
        double z = target.getZ() + spreadRadius * Math.cos(spreadAngle);
        return new Vec3(x, target.getY(), z);
    }

    private void tickSteal() {
        CorpseEntity target = corpse;
        if (target == null || !target.isAlive()) {
            // Corpse vanished mid-dwell (canContinueToUse()'s isAcquirableCorpse check already
            // ran at the START of this tick, but tick() itself runs after that, so a same-tick
            // removal is still possible in principle) -- nothing to resolve, just fly off.
            enterFlee(null);
            return;
        }
        // Finding 3 -- defend the theft itself, not only the LAND timeout path that used to feed
        // it a from-range crow: require the crow to be genuinely AT the corpse before a theft is
        // allowed to resolve. Checked every STEAL tick (not just once at entry) so a crow
        // knocked or nudged away mid-dwell by something else fighting for MoveControl can't
        // still cash in the dwell it already banked.
        if (crow.distanceToSqr(target) > STEAL_PROXIMITY_DIST_SQ) {
            enterFlee(null);
            return;
        }
        if (ticksInPhase < CrowConfig.STEAL_DELAY_TICKS.get()) {
            return;
        }
        resolveTheft(target);
    }

    /**
     * Resolves the theft attempt via {@link CorpseEntity#consumeCrowStealItem()} and always
     * ends by entering FLEE -- see the class javadoc's "A failed steal still ends via FLEE"
     * section for why an empty result is routed through the same exit as a successful one.
     */
    private void resolveTheft(CorpseEntity target) {
        ItemStack stolen = target.consumeCrowStealItem();
        if (!stolen.isEmpty()) {
            // Hand-replicated EntityCrow.onGetItem(ItemEntity)'s own two-line effect -- see
            // class javadoc's "Steal handoff" section for why onGetItem itself can't be called
            // here (it wants an ItemEntity this path never has) and why seedThrowerID is
            // deliberately left untouched (that's onGetItem's own thrown-item taming path; a
            // corpse is not a player's throw).
            if (!crow.getMainHandItem().isEmpty()) {
                crow.spawnAtLocation(crow.getMainHandItem(), 0.0F);
            }
            crow.setItemInHand(InteractionHand.MAIN_HAND, stolen);
            crow.peck();
        }
        enterFlee(null);
    }

    // ---- FLEE ---------------------------------------------------------------------------------

    /**
     * D7/§5.2's pure-proximity threat scan, checked every tick this goal is active except while
     * already in FLEE -- a threat detected mid-flee doesn't need to retarget anything (unlike
     * {@code AMFlyCorpseFleeGoal}'s R2-3 retarget fix for flies, a crow has no "landed" state to
     * protect and simply keeps flying away from wherever it already started fleeing). See class
     * javadoc's FLEE section for the two triggers' full source-verified justification.
     */
    private void checkForFleeTrigger() {
        if (!(crow.level() instanceof ServerLevel serverLevel)) return;

        // Player half -- level.getNearestPlayer is a cheap native player-list scan, not an AABB
        // entity query, so it runs unthrottled every tick for maximum responsiveness (the same
        // reasoning AMSoulVultureCorpseGoal/NaturalistVultureCorpseGoal both rely on for their
        // own per-tick getNearestPlayer calls).
        Player playerThreat = findPlayerThreat(serverLevel);
        if (playerThreat != null) {
            enterFlee(playerThreat);
            return;
        }

        // Vulture half is a real getEntitiesOfClass AABB query -- throttled, unlike the player
        // check above (§5.2 explicitly calls this out).
        if (crow.tickCount % FLEE_THREAT_SCAN_INTERVAL_TICKS != 0) return;
        LivingEntity vultureThreat = findVultureThreat(serverLevel);
        if (vultureThreat != null) {
            enterFlee(vultureThreat);
        }
    }

    @Nullable
    private Player findPlayerThreat(ServerLevel level) {
        double radius = CrowConfig.PLAYER_FLEE_RADIUS.get();
        if (radius <= 0.0D) return null;
        return level.getNearestPlayer(crow.getX(), crow.getY(), crow.getZ(), radius,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR);
    }

    @Nullable
    private LivingEntity findVultureThreat(ServerLevel level) {
        double radius = CrowConfig.VULTURE_FLEE_RADIUS.get();
        if (radius <= 0.0D) return null;
        AABB box = crow.getBoundingBox().inflate(radius);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box, this::isVultureThreatCandidate);

        LivingEntity nearest = null;
        double nearestDistSq = radius * radius;
        for (LivingEntity candidate : candidates) {
            double distSq = crow.distanceToSqr(candidate);
            if (distSq <= nearestDistSq) {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private boolean isVultureThreatCandidate(Entity candidate) {
        if (!candidate.isAlive()) return false;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(candidate.getType());
        return NATURALIST_VULTURE_ID.equals(id) || AM_SOUL_VULTURE_ID.equals(id);
    }

    /**
     * Residual 1 (R2 review) -- the shared "away from whatever is currently in {@link #fleeFrom}"
     * derivation, factored out so both {@link #enterFlee} (which must establish a destination the
     * instant FLEE begins -- see that method's own javadoc) and {@link #tickFlee}'s defensive
     * re-derive use the identical fallback chain: {@code getBlockInViewAway}, then
     * {@code getBlockGrounding}. Reads {@link #fleeFrom}/{@link #corpse} rather than taking a
     * parameter because both call sites want it evaluated against whichever threat is current at
     * the moment of the call, not one captured earlier. Null-threat case (a failed/successful
     * theft, or a corpse that vanished mid-approach/land): falls back to {@code corpse.position()}
     * and finally {@code crow.position()} if even the corpse is already gone.
     */
    @Nullable
    private Vec3 computeFleeDestination() {
        Vec3 threatPos = fleeFrom != null ? fleeFrom.position()
                : corpse != null ? corpse.position() : crow.position();
        Vec3 away = crow.getBlockInViewAway(threatPos, 0);
        if (away == null) {
            away = crow.getBlockGrounding(threatPos);
        }
        return away;
    }

    private void tickFlee() {
        if (fleeDestination == null) {
            // Residual 1 (R2 review) -- normally unreached now that enterFlee() establishes
            // fleeDestination up front (see that method's javadoc); kept as a defensive re-derive
            // rather than deleted, per this fix's own instructions, in case fleeDestination is
            // ever null here for a reason other than the "episode over" signal tickFlee() itself
            // sets below.
            fleeDestination = computeFleeDestination();
            if (fleeDestination == null) {
                // Both native helpers refused (blocked line of sight / no ground found nearby)
                // -- nothing sensible left to fly toward. End the episode here rather than
                // stall in place, mirroring AMCrowMobbingGoal.tickBreakOff()'s identical escape.
                ticksInPhase = FLEE_TIMEOUT_TICKS + 1;
                return;
            }
        }

        crow.setFlying(true);
        crow.getMoveControl().setWantedPosition(fleeDestination.x(), fleeDestination.y(), fleeDestination.z(),
                CrowConfig.APPROACH_SPEED.get());

        if (crow.distanceToSqr(fleeDestination) < FLEE_ARRIVE_DIST_SQ || ticksInPhase > FLEE_TIMEOUT_TICKS) {
            // Arrived (or gave up) -- nulling this is what canContinueToUse()'s FLEE branch
            // reads as "episode over" (the same breakOffTarget-null idiom AMCrowMobbingGoal
            // uses for BREAK_OFF).
            fleeDestination = null;
        }
    }

    /**
     * Residual 1 (R2 review) -- {@link #fleeDestination} is now computed HERE, synchronously,
     * rather than left {@code null} for {@link #tickFlee} to fill in lazily on its first run.
     * Two of this goal's three FLEE entry paths ({@link #tickSteal}, {@link #tickLand}) call this
     * method from INSIDE {@link #tick}'s {@code switch}, i.e. AFTER dispatch already ran for the
     * current tick -- {@link #tickFlee} would then not run again until the NEXT tick, and by then
     * {@link #canContinueToUse}'s FLEE branch would already have seen {@code fleeDestination ==
     * null} together with {@code ticksInPhase > 0} (incremented by {@link #tick}'s own trailing
     * {@code ticksInPhase++}, which always runs at least once between any {@code enterFlee()} call
     * and the following {@code canContinueToUse()} check) and stopped the goal before
     * {@link #tickFlee} ever got to compute anything. Only the third path
     * ({@link #checkForFleeTrigger}, which runs BEFORE the switch) happened to dodge this, purely
     * because its {@code enterFlee} call let the SAME tick's dispatch fall straight into
     * {@link #tickFlee}. Computing the destination here closes the gap for all three paths
     * uniformly instead of depending on which side of the switch each one happens to call from.
     */
    private void enterFlee(@Nullable LivingEntity threat) {
        phase = Phase.FLEE;
        ticksInPhase = 0;
        fleeFrom = threat;
        fleeDestination = computeFleeDestination();
    }

    private void enterPhase(Phase next) {
        phase = next;
        ticksInPhase = 0;
    }
}
