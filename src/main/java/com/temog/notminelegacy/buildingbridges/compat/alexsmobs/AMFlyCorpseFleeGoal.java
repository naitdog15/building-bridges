package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;

/**
 * The "retreat and return" half of the corpse-fly behaviour (see {@link AMFlyCorpseAttractionGoal}
 * for the approach/hover/land half).
 *
 * <p><b>Round 2 — no longer built on vanilla {@link net.minecraft.world.entity.ai.goal.AvoidEntityGoal}.</b>
 * The first cut extended it directly (mirroring {@code AMBlueJayAvoidPlayerGoal}), but playtest
 * showed flies simply never fled. Root cause, traced through vanilla source rather than guessed:
 * {@code AvoidEntityGoal.canUse()} computes its flee destination via
 * {@code DefaultRandomPos.getPosAway(...)}, which filters every candidate point through
 * {@code GoalUtils.isNotStable(navigation, pos)} → {@code navigation.isStableDestination(pos)}.
 * AM's {@code EntityFly} overrides that check on its own {@code FlyingPathNavigation} to require
 * solid ground directly below the candidate — a sensible rule for ordinary wandering, but it means
 * random "away from the player" points sampled in open air very often get rejected, so
 * {@code getPosAway} frequently returns null and {@code canUse()} silently fails. This goal instead
 * computes its own simple "directly away from the threat, in open air" destination and issues it
 * straight to {@code navigation.moveTo(...)} — bypassing {@code DefaultRandomPos} (and its
 * stability filter) entirely, the same way {@link AMFlyCorpseAttractionGoal} already successfully
 * drives approach/hover/landing with direct {@code moveTo} calls.
 *
 * <p>Scoped to corpse-attracted flies only — {@link #canUse()} bails immediately when
 * {@link AMFlyCorpseAttractionGoal#getCorpse()} is null, so a fly with no corpse interest never
 * gains a blanket "flee all players" behaviour (that would be a much bigger change than asked for,
 * and isn't scoped to this bridge). Registered at a higher priority (lower number) than the
 * attraction goal so it preempts hovering/landing the instant a nearby player is genuinely
 * disturbing it; interrupting the attraction goal naturally re-arms {@code FlyingMoveControl}'s
 * flight path (see that goal's javadoc for why landed flies otherwise have no gravity to fight), so
 * no explicit "take off" step is needed here — issuing any flee-path {@code moveTo} does it for
 * free.
 *
 * <p><b>Round 3 — triggers on activity, not mere proximity.</b> The first cut fled ANY player
 * within range, landed or not, and only the AIRBORNE case had a stillness-based return timer — a
 * landed fly triggered "immediately/unconditionally on proximity alone." In practice this meant a
 * player who simply stood near a corpse (not doing anything) kept the fly permanently unable to
 * settle: the moment it returned and got close enough to try landing again, the SAME stationary
 * player was still within range and re-triggered another flee — an endless flee/return cycle with
 * no landing ever actually happening. Fixed by requiring the tracked player to be {@link
 * #isNoisy(Player)} — actively moving AND not crouching — before a flee starts OR continues, for
 * BOTH radii below; mere presence, however close, no longer does anything on its own. A player who
 * has been standing motionless the whole time a fly is nearby simply never triggers it, landed or
 * airborne — the fly settles right next to them.
 *
 * <p><b>Two wake-up trigger radii</b> — a landed fly is far less alert than an airborne one (it's
 * folded up, sound-muted, not watching for approach the way a flying fly is), so {@link #canUse()}
 * branches on {@link AMFlyCorpseAttractionGoal#isLanded()} for the RANGE only (the activity
 * requirement above applies identically to both):
 * <ul>
 *   <li><b>Airborne</b> — {@link #AIRBORNE_TRIGGER_RANGE} (4 blocks).</li>
 *   <li><b>Landed</b> — {@link #LANDED_TRIGGER_RANGE} instead: a short, sculk-sensor-style
 *   "vibration" radius (2 blocks) — close enough to read as a startle at a nearby disturbance
 *   rather than watching someone approach from across the room. Crouching still suppresses it here
 *   too, matching real sculk sensors/the Warden (this reverses an earlier, now-superseded
 *   iteration of this goal, which deliberately did NOT exempt sneaking at the 2-block radius —
 *   that call predates activity-gating existing at all and is no longer the current design).</li>
 * </ul>
 *
 * <p>{@link #isNoisy(Player)} tracks a single "currently watched" player's position continuously —
 * across BOTH active flees and idle (not-fleeing) evaluations of {@link #canUse()}, which run every
 * tick regardless — comparing it tick-to-tick rather than resetting to "unknown" every time this
 * goal starts or stops. That persistence matters: an early version reset its baseline in
 * {@link #stop()}, which meant every fresh return-and-reapproach re-observed the SAME stationary
 * player with no prior position to compare against and (wrongly) treated that as "just moved" —
 * reproducing the exact endless-cycle bug this round exists to fix, just once per return leg
 * instead of continuously. A never-before-seen player (or the moment the nearest player changes)
 * is instead treated as quiet by default until an actual position delta is observed on a
 * subsequent tick — so a player already standing still before the fly ever noticed them doesn't
 * get flagged as "moved" on first sight either.
 *
 * <p>Once an ACTIVE flee is under way, {@link #shouldKeepFleeing(Player)} adds a grace period on
 * top of the same activity check: {@link #RETURN_AFTER_STILL_TICKS} of continued quiet before
 * giving up, or reaching {@link #SAFE_DISTANCE} — whichever comes first — so a brief pause
 * mid-approach doesn't instantly call off the flee. That grace period does NOT apply to the
 * initial trigger in {@link #canUse()} — starting a new flee requires the player to be noisy RIGHT
 * NOW, no leeway.
 *
 * <p><b>Round 4 — hard panic on a hit.</b> A player directly hitting a fly (or another fly nearby
 * one that gets hit) should react immediately and unconditionally, bypassing every nuance above —
 * no noise/crouch gating, no stillness grace period. {@link #canUse()} checks
 * {@link IAMFlyLandable#buildingbridges$hasPanicRequest()} first, ahead of the normal scan/activity
 * path; {@code AMFlyHitPanicMixin} is what actually sets that request (on a vanilla
 * {@code LivingEntity#hurt} hit, scoped to {@code EntityFly} + player-caused damage), and applies
 * it to both the hit fly and every {@code EntityFly} within its own neighbour radius, all naming
 * the same attacker as the thing to flee from — a disturbance ripples outward, not just the one
 * fly that got hit.
 *
 * <p><b>Round 5 — non-player panic sources (LB-06), and two panic-consumption holes
 * (LB-06-07-PLAN-R2 §R2-3).</b> LB-06 needed a vulture landing on a corpse to scatter nearby
 * flies the same way a hit does, via the same {@link IAMFlyLandable#buildingbridges$requestPanic}
 * channel. That exposed a defect Round 4 didn't: {@link #fleeFrom} was typed {@link Player}, so
 * {@code panicSource instanceof Player player ? player : findNearestThreat(...)} silently
 * degraded a vulture-named panic into a nearest-*player* scan — which usually finds nobody, so
 * the fly never fled at all. Fixed by widening {@link #fleeFrom} to {@link LivingEntity}. This is
 * additive, not a rewrite: the proximity/activity scan path below —
 * {@link #isNoisy(Player)}, {@link #trackedPlayer}, {@link #trackedPos}, {@link
 * #scanForThreat(float)}, {@link #findNearestThreat(float)} — stays {@link Player}-only and
 * behaves exactly as Rounds 2-4 left it; only the hard-panic branch and
 * {@link #shouldKeepFleeing(LivingEntity)} gained a non-player case. {@link #moveAway()} already
 * dealt in raw positions, so widening the field was enough there without any change to it.
 * {@link #shouldKeepFleeing(LivingEntity)} branches on the threat's type: a {@link Player} threat
 * keeps the Round 3 activity-plus-grace-period logic verbatim; a non-player threat (currently
 * only a landing vulture) has no crouching/standing-still concept to read — feeding it into
 * {@link #isNoisy(Player)} would be a type error, and there is no equivalent signal to substitute
 * — so it instead runs for a flat {@link #NON_PLAYER_PANIC_DURATION_TICKS}, with the same
 * {@link #SAFE_DISTANCE} exit as the player case.
 *
 * <p>Three holes surfaced once {@code VultureLandingScatter}'s actual shape was reviewed (it
 * sprays a panic request at every fly within a fixed radius of the corpse, most of which are not
 * corpse-engaged) — all three fixed here, and all three easy to accidentally undo later, so read
 * this before touching {@link #canUse()} or {@link #tick()} again:
 * <ul>
 *   <li><b>Hole A — the request used to be consumed before the corpse check.</b> The pre-Round-5
 *   {@link #canUse()} cleared any pending panic request unconditionally at the very top, THEN
 *   returned {@code false} if {@link AMFlyCorpseAttractionGoal#getCorpse()} was {@code null}. A
 *   scatter hitting a dozen flies near a corpse, most not corpse-engaged, meant most of those
 *   flies permanently discarded a request that was never actually theirs to act on — and the
 *   corpse-engaged flies the scatter actually meant to scare had no guarantee their own request
 *   would still be there by the time a later tick's {@code canUse()} got around to reading it.
 *   Fixed by moving the {@code getCorpse() == null} early-return ABOVE the panic check entirely,
 *   so a non-engaged fly never touches the request at all. The original unconditional-consume
 *   existed only to stop a stale request firing at some confusing later time once a fly finally
 *   did pick up a corpse — {@link IAMFlyLandable#PANIC_REQUEST_EXPIRY_TICKS} now covers that same
 *   concern instead (see {@link IAMFlyLandable}'s Expiry note), without punishing every
 *   not-yet-engaged fly the scatter happens to sweep over.</li>
 *   <li><b>Hole B — {@link #canUse()} is never re-checked while this goal is already running.</b>
 *   That's {@code GoalSelector}'s contract, not a bug in this class — but it means a vulture
 *   landing while a fly is already mid-flee from an earlier player disturbance would leave the
 *   vulture's panic request queued, invisible to anything, until the player-flee ended on its
 *   own; only THEN would the next {@link #canUse()} evaluation pick it up, firing what reads to a
 *   player as a bizarre, delayed second flee moments after the first one stopped. Fixed in
 *   {@link #tick()}: while already fleeing, a still-live (non-expired) panic request is consumed
 *   and immediately folded into the CURRENT flee — {@link #fleeFrom} is retargeted to the new
 *   source and an immediate {@link #moveAway()} is issued — rather than left to queue behind it.
 *   </li>
 *   <li><b>Hole C — the player-position baseline went stale during a non-player flee (LB-06-07
 *   review, Finding 1).</b> {@link #trackedPlayer}/{@link #trackedPos} were previously refreshed
 *   ONLY from inside {@link #isNoisy(Player)}, and the non-player flee path never called it — so a
 *   vulture-triggered flee (up to {@link #NON_PLAYER_PANIC_DURATION_TICKS} ticks) left that
 *   baseline frozen for its whole duration. The very next {@link #isNoisy(Player)} call once the
 *   vulture flee ended then compared the player's CURRENT position against a baseline up to 40
 *   ticks stale, so a player who had moved during the vulture flee but was now standing still read
 *   as "just moved" and triggered a spurious full player flee — reproducing the exact Round 3
 *   endless flee/return bug this class exists to prevent (see that paragraph above). Fixed in
 *   {@link #tick()}: whenever {@link #fleeFrom} is not a {@link Player}, the SAME throttled
 *   {@link #scanForThreat(float)} lookup {@link #canUse()} already relies on is used to find the
 *   nearest player and feed it through {@link #isNoisy(Player)} purely to refresh the baseline —
 *   the returned "is noisy" verdict is discarded, so this can never itself start or stop a flee,
 *   and a non-player threat is never itself passed to {@link #isNoisy(Player)}. When
 *   {@link #fleeFrom} IS a {@link Player}, this refresh is skipped entirely: {@link
 *   #shouldKeepFleeing(LivingEntity)}'s existing per-tick {@link #isNoisy(Player)} call on that
 *   SAME {@link #fleeFrom} instance already keeps the baseline current, and running a second,
 *   independent scan-derived lookup alongside it could occasionally resolve a DIFFERENT nearby
 *   player and stomp {@link #trackedPlayer} out from under that call — this guard is what keeps
 *   player flee semantics byte-for-byte unchanged.
 *   <p>Hole C's own fix above had two residual defects, caught by a cross-model review of the
 *   first patch rather than by playtest (LB-06-07-PLAN-R2 §R2-3) — both fixed here, neither
 *   changing what the {@link #tick()} baseline-refresh block above does, only how completely and
 *   how cheaply it does it:
 *   <ul>
 *     <li><b>(a) — the baseline was never RESET when the scan found no player in range.</b> The
 *     block above only called {@link #isNoisy(Player)} when {@link #scanForThreat(float)}
 *     returned non-null; if the tracked player walked OUT of scan range during a vulture flee,
 *     {@link #trackedPlayer}/{@link #trackedPos} were left frozen at their last value, and if that
 *     same player later walked back IN, {@link #isNoisy(Player)} compared their current position
 *     against that stale baseline and could still produce the exact spurious flee this whole fix
 *     exists to prevent. Fixed: when the scan returns null, {@link #trackedPlayer}/{@link
 *     #trackedPos} are cleared, which restores {@link #isNoisy(Player)}'s existing "a newly
 *     observed player is quiet until an actual delta is seen" rule (documented above, under Round
 *     3) for whoever the fly next notices — consistent with, not a departure from, that rule.</li>
 *     <li><b>(b) — {@link #scanForThreat(float)} never cached a NEGATIVE result</b>, despite the
 *     World-tick-cost paragraph below claiming the scan is throttled. With {@link #cachedThreat}
 *     {@code null} — the common case while fleeing a non-player threat with no player nearby —
 *     the old {@code cachedThreat != null} guard failed on every call, so it fell through to a
 *     real {@link #findNearestThreat(float)} scan every tick regardless of {@link #scanCooldown},
 *     exactly on the hot path Hole C's own new call site put on every tick of every non-player
 *     flee. Fixed by adding {@link #threatCacheValid}: a cached {@code null} is now trusted for
 *     the same {@link #THREAT_SCAN_INTERVAL_TICKS} window as a cached non-null threat, while a
 *     cached non-null threat that has since died or left range still forces an immediate re-scan
 *     exactly as before — {@link #scanForThreat(float)}'s return value for a given world state is
 *     unchanged, only how often it recomputes it.</li>
 *     <li><b>(c) — that same threatCacheValid fix was not RANGE-aware (caught by a
 *     further cross-model review pass, not by playtest).</b> {@link #scanForThreat(float)}
 *     is called with two different radii — {@link #LANDED_TRIGGER_RANGE} (2 blocks)
 *     from {@link #canUse()} while landed, {@link #AIRBORNE_TRIGGER_RANGE} (4 blocks) while
 *     airborne (and from the {@link #tick()} baseline-refresh call above) — and a fly can
 *     take off or land while a cached result from the OTHER radius is still within its
 *     cooldown window. A cached non-null threat was already safe from this: it is
 *     re-validated against whatever range the CURRENT call passes before being trusted, so a
 *     threat found at 2 blocks still correctly passes a subsequent 4-block check. But a
 *     cached {@code null} carried no memory of which radius produced it, so a null from a
 *     NARROW 2-block landed scan was trusted outright by a subsequent WIDE 4-block airborne
 *     query — silently missing a player standing 2-4 blocks away for the rest of the
 *     cooldown window, a real player-facing regression versus the previously-unthrottled
 *     null path (a player could walk in, move, and stop inside that window without ever
 *     tripping a flee). Fixed by adding {@link #threatCacheRange}, recording the range the
 *     cache was last populated at: a cached null is now trusted only when the CURRENT
 *     query is at most that recorded range (see the inline comment at the check itself for
 *     why that direction, and only that direction, holds — nothing found in a WIDER
 *     search means nothing is in a narrower one, but a null from a NARROW search says
 *     nothing about a wider one). Also invalidated {@link #threatCacheValid} in both
 *     {@link #start()} and {@link #stop()}, since the cache previously survived unchanged
 *     across separate flee episodes with no relation to either.</li>
 *   </ul></li>
 * </ul>
 *
 * <p><b>World-tick cost.</b> {@link #canUse()} is evaluated every server tick for every
 * corpse-attracted fly (that's how {@code GoalSelector} works for any not-currently-running goal),
 * and a busy corpse can easily have several flies at once — so its threat scan needed to be cheap
 * and infrequent, not both expensive and constant. {@link #findNearestThreat(float)} uses
 * {@code level.getNearestPlayer(x, y, z, range, predicate)} — a linear scan over the level's own
 * (typically tiny) tracked-player list — instead of {@code getEntitiesOfClass}, which walks
 * chunk-section entity storage for an AABB query even though the *result* is filtered down to
 * players either way. {@link #scanForThreat(float)} only actually re-scans every
 * {@link #THREAT_SCAN_INTERVAL_TICKS} ticks, reusing the last result in between — cheaply
 * re-validated each tick (liveness + still-in-range) against the SAME cached {@code Player}
 * reference (no scan), and only forced to re-scan early if that cheap check fails. The activity
 * check itself ({@link #isNoisy(Player)}, {@code isCrouching()} + a position comparison) is a
 * couple of field reads — free — so gating on it added no new per-tick cost on top of the existing
 * scan throttling.
 */
public class AMFlyCorpseFleeGoal extends Goal {

    private static final float AIRBORNE_TRIGGER_RANGE = 4.0F;
    private static final float LANDED_TRIGGER_RANGE = 2.0F;
    private static final double FLEE_SPEED = 1.4D;
    /** How far (blocks) each flee hop tries to put between the fly and the threat. */
    private static final double FLEE_HOP_DISTANCE = 5.0D;
    /** How far the fly must actually be from the threat before it's considered safe again,
     *  regardless of activity — gives a hysteresis buffer past the trigger radius. */
    private static final double SAFE_DISTANCE = 8.0D;
    /** How often, while fleeing and idle (nav done), a fresh flee hop is issued. */
    private static final int PATH_RECALC_INTERVAL = 10;
    /** How long an active flee's tracked player must stay quiet before the fly gives up and
     *  returns — a grace period, NOT applied to the initial trigger (see class javadoc). */
    private static final int RETURN_AFTER_STILL_TICKS = 40;
    /** Round 5: flat panic duration for a non-player {@link #fleeFrom} (currently only a landing
     *  vulture), which has no crouching/still concept for {@link #shouldKeepFleeing(LivingEntity)}
     *  to read activity from — see class javadoc. Same tick count as
     *  {@link #RETURN_AFTER_STILL_TICKS} since no vulture-specific playtest data exists yet to
     *  justify a different one; kept as a SEPARATE constant rather than reusing that one directly
     *  because the two represent different concepts (a grace period after last-observed activity
     *  vs. a flat duration with no activity signal at all) and may need to diverge once this is
     *  actually played. */
    private static final int NON_PLAYER_PANIC_DURATION_TICKS = 40;
    /** Movement below this (squared, blocks) between checks counts as "not moving". */
    private static final double STILL_EPSILON_SQ = 0.01D;
    /** How often (ticks) {@link #canUse()} actually re-scans for a threat, rather than reusing the
     *  cached result — see class javadoc's world-tick-cost note. */
    private static final int THREAT_SCAN_INTERVAL_TICKS = 5;

    private final EntityFly fly;
    private final AMFlyCorpseAttractionGoal attractionGoal;
    private final IAMFlyLandable landable;

    /** Round 5: widened from {@link Player} to {@link LivingEntity} so a non-player hard-panic
     *  source (a landing vulture) can be tracked directly instead of degrading to a nearest-player
     *  scan that usually finds nobody — see class javadoc. The proximity/activity scan path below
     *  ({@link #trackedPlayer}, {@link #scanForThreat}, {@link #findNearestThreat}) is unaffected
     *  and still only ever assigns a {@link Player} here. */
    @Nullable
    private LivingEntity fleeFrom;
    /** The player {@link #isNoisy(Player)} is currently comparing positions against — persists
     *  across flee sessions, deliberately not cleared in {@link #stop()} (see class javadoc). */
    @Nullable
    private Player trackedPlayer;
    @Nullable
    private Vec3 trackedPos;
    private int stillTicks;
    private int recalcCooldown;
    private int scanCooldown;
    @Nullable
    private Player cachedThreat;
    /** Round 5 residual fix (Hole (b), LB-06-07-PLAN-R2 §R2-3, see class javadoc): distinguishes
     *  "no scan has produced a trustworthy result yet" from "the last scan trustworthily found no
     *  threat" — {@link #cachedThreat} being {@code null} used to mean only the latter to callers
     *  but was read by {@link #scanForThreat(float)} as if it meant the former, defeating the
     *  cooldown for the common no-player-nearby case. Set {@code true} every time
     *  {@link #scanForThreat(float)} performs a real scan; never otherwise. */
    private boolean threatCacheValid;
    /** Round 5 residual fix (part (c), see class javadoc): the range {@link #scanForThreat}
     *  was called at when it last populated {@link #cachedThreat} as {@code null}. A cached
     *  {@code null} is only trustworthy for a query range {@code <=} this value — nothing
     *  was found within a WIDER search, so nothing is within a narrower one; but a null from a
     *  NARROW search says nothing about a WIDER one, so a query asking a wider range than this
     *  must force a real re-scan rather than trust the cached null. Meaningless whenever {@link
     *  #cachedThreat} is non-null — the non-null path is re-validated against the current
     *  range directly instead (see {@link #scanForThreat(float)}) and never consults this field. */
    private float threatCacheRange;

    public AMFlyCorpseFleeGoal(EntityFly fly, AMFlyCorpseAttractionGoal attractionGoal) {
        this.fly = fly;
        this.attractionGoal = attractionGoal;
        this.landable = (IAMFlyLandable) fly;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!FlyConfig.bridgeEnabled()) {
            return false;
        }
        // Round 5 fix (Hole A, see class javadoc): the corpse-engagement check now runs BEFORE
        // the panic request is ever read, let alone consumed. A vulture-landing scatter sprays a
        // panic request at every fly in a radius regardless of corpse engagement, so a non-engaged
        // fly must never touch — and thereby permanently discard — a request that isn't its to
        // act on. The expiry on IAMFlyLandable#hasPanicRequest now covers "stale request fires
        // confusingly later", which used to be this method's job to prevent by consuming early.
        if (attractionGoal.getCorpse() == null) {
            return false;
        }

        if (landable.buildingbridges$hasPanicRequest()) {
            Entity panicSource = landable.buildingbridges$clearPanicRequest();
            // Hard panic: no noise/crouch gating, no stillness leeway — a hit or a landing
            // vulture is as urgent as a threat gets. Flee from the named source when there is one
            // (the normal case — every current producer names one: AMFlyHitPanicMixin names the
            // attacker, VultureLandingScatter names the vulture); fall back to a live
            // player-proximity scan only if that's ever unavailable. Round 5: widened from
            // `instanceof Player` to `instanceof LivingEntity` so a non-player source like a
            // vulture is used directly instead of being silently discarded — see class javadoc.
            fleeFrom = panicSource instanceof LivingEntity living ? living : findNearestThreat(AIRBORNE_TRIGGER_RANGE);
            if (fleeFrom == null) {
                return false;
            }
            stillTicks = 0;
            return true;
        }

        float range = attractionGoal.isLanded() ? LANDED_TRIGGER_RANGE : AIRBORNE_TRIGGER_RANGE;
        Player nearest = scanForThreat(range);
        if (nearest == null || !isNoisy(nearest)) {
            return false;
        }
        fleeFrom = nearest;
        stillTicks = 0;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!FlyConfig.bridgeEnabled()) {
            return false;
        }
        if (fleeFrom == null || !fleeFrom.isAlive()) {
            return false;
        }
        return shouldKeepFleeing(fleeFrom);
    }

    @Override
    public void start() {
        recalcCooldown = 0;
        // Round 5 residual fix (part (c), see class javadoc): never let a threat cache populated
        // during idle canUse() evaluation (or a previous flee episode) answer for this new one.
        threatCacheValid = false;
        moveAway();
    }

    @Override
    public void tick() {
        // Round 5 fix (Hole C, see class javadoc — LB-06-07 review Finding 1): keep the
        // player-position baseline moving forward even while fleeing a NON-player threat, so it
        // never goes stale for the whole duration of a vulture-triggered flee. Reuses
        // scanForThreat()'s existing throttle/cache rather than scanning fresh every tick, and
        // discards the "is noisy" verdict entirely — this call exists purely to observe motion,
        // never to decide anything, and a non-player fleeFrom (a vulture) is never itself passed
        // to isNoisy(Player). Skipped whenever fleeFrom IS a Player: shouldKeepFleeing(LivingEntity)
        // already refreshes the baseline every tick against that SAME player via
        // canContinueToUse(), and running this independent scan-derived lookup alongside it could
        // occasionally resolve a DIFFERENT nearby player and stomp trackedPlayer out from under
        // that call — this guard is load-bearing for keeping player flee semantics unchanged, do
        // not remove it.
        if (fleeFrom != null && !(fleeFrom instanceof Player)) {
            Player nearestForBaseline = scanForThreat(
                    attractionGoal.isLanded() ? LANDED_TRIGGER_RANGE : AIRBORNE_TRIGGER_RANGE);
            if (nearestForBaseline != null) {
                isNoisy(nearestForBaseline);
            } else {
                // Round 5 residual fix (Hole (a), see class javadoc): no player in range means
                // there is nothing trustworthy left to compare against — CLEAR the baseline
                // rather than leaving it frozen on whoever was last tracked. Otherwise a player
                // who walks out of range mid-flee and back in later gets compared against a
                // stale pre-flee position and can still trip the exact spurious-flee bug this
                // class exists to prevent. Clearing restores isNoisy(Player)'s existing
                // never-before-seen-player rule (quiet until an actual delta is observed) for
                // whichever player the fly notices next.
                trackedPlayer = null;
                trackedPos = null;
            }
        }

        // Round 5 fix (Hole B, see class javadoc): canUse() is only ever consulted by
        // GoalSelector while this goal ISN'T already the running one, so a panic that arrives
        // mid-flee (a vulture touching down while a fly is already fleeing a player, say) would
        // otherwise sit queued until the CURRENT flee ends on its own, then fire as a confusing,
        // delayed second flee moments later. Checking here instead folds a fresh threat straight
        // into the flee already under way.
        if (landable.buildingbridges$hasPanicRequest()) {
            Entity panicSource = landable.buildingbridges$clearPanicRequest();
            if (panicSource instanceof LivingEntity living) {
                fleeFrom = living;
                stillTicks = 0;
                recalcCooldown = PATH_RECALC_INTERVAL;
                moveAway();
                return;
            }
            // No usable source named — shouldn't happen with either current producer, both of
            // which always name one — so just let the flee already under way continue rather
            // than losing it over an unusable retarget.
        }

        if (fly.getNavigation().isDone() && recalcCooldown-- <= 0) {
            recalcCooldown = PATH_RECALC_INTERVAL;
            moveAway();
        }
    }

    @Override
    public void stop() {
        if (!FlyConfig.bridgeEnabled()) {
            fly.getNavigation().stop();
        }
        fleeFrom = null;
        stillTicks = 0;
        // Round 5 residual fix (part (c), see class javadoc): a threat cache left valid across the
        // boundary into idle canUse() polling (or into a later, unrelated flee episode) is exactly
        // the kind of state this goal must not carry forward wholesale.
        threatCacheValid = false;
    }

    /** Whether an already-active flee against {@code threat} should continue. Reaching
     *  {@link #SAFE_DISTANCE} always ends it outright, regardless of threat type. Beyond that,
     *  Round 5 branches by type (see class javadoc):
     *  <ul>
     *    <li>{@link Player} — unchanged since Round 3: quiet counts down toward
     *    {@link #RETURN_AFTER_STILL_TICKS} before giving up, rather than ending the instant they
     *    pause; noisy resets that grace timer.</li>
     *    <li>Anything else (currently only a landing vulture) — no activity signal exists to read
     *    (no crouching, no "standing still"), so it simply runs for a flat
     *    {@link #NON_PLAYER_PANIC_DURATION_TICKS} instead of gating on one.</li>
     *  </ul>
     */
    private boolean shouldKeepFleeing(LivingEntity threat) {
        if (fly.distanceToSqr(threat) > SAFE_DISTANCE * SAFE_DISTANCE) {
            return false;
        }
        if (threat instanceof Player player) {
            if (isNoisy(player)) {
                stillTicks = 0;
                return true;
            }
            stillTicks++;
            return stillTicks < RETURN_AFTER_STILL_TICKS;
        }
        stillTicks++;
        return stillTicks < NON_PLAYER_PANIC_DURATION_TICKS;
    }

    /** True when {@code player} is actively moving and not crouching — crouch-walking, or simply
     *  standing still, doesn't count (explicit user call, mirrors real sneaking suppressing
     *  vibrations). Continuously updates {@link #trackedPos} so movement is judged tick-to-tick
     *  against the CURRENT baseline, not reset to "unknown" between flee sessions — see class
     *  javadoc for why that persistence is what actually fixes the endless-cycle bug. A newly
     *  observed player (first sighting, or the nearest player just changed) has no prior position
     *  to compare against and is treated as quiet until an actual delta shows up on a later tick. */
    private boolean isNoisy(Player player) {
        Vec3 pos = player.position();
        boolean moved = player == trackedPlayer && trackedPos != null
                && trackedPos.distanceToSqr(pos) > STILL_EPSILON_SQ;
        trackedPlayer = player;
        trackedPos = pos;
        return moved && !player.isCrouching();
    }

    /** Picks a point away from the threat (with some rotational + vertical jitter so repeated
     *  hops don't all aim at the exact same spot) and issues it directly to the navigator —
     *  deliberately NOT via {@code DefaultRandomPos} (see class javadoc). */
    private void moveAway() {
        if (fleeFrom == null) return;

        Vec3 diff = fly.position().subtract(fleeFrom.position());
        Vec3 awayDir;
        if (diff.lengthSqr() < 1.0E-4D) {
            double angle = fly.getRandom().nextDouble() * Math.PI * 2.0D;
            awayDir = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        } else {
            awayDir = diff.normalize();
        }

        // Rotate the away direction by up to +/-54 degrees so consecutive hops fan out rather
        // than repeatedly retrying the exact same (possibly obstructed) point.
        double jitterAngle = (fly.getRandom().nextDouble() - 0.5D) * (Math.PI * 0.6D);
        double cos = Math.cos(jitterAngle);
        double sin = Math.sin(jitterAngle);
        Vec3 jitteredDir = new Vec3(
                awayDir.x * cos - awayDir.z * sin,
                0.0D,
                awayDir.x * sin + awayDir.z * cos);

        double verticalJitter = fly.getRandom().nextDouble() * 1.5D; // upward-biased scatter
        Vec3 target = fly.position().add(jitteredDir.scale(FLEE_HOP_DISTANCE)).add(0.0D, verticalJitter, 0.0D);
        fly.getNavigation().moveTo(target.x, target.y, target.z, FLEE_SPEED);
    }

    /** Reuses the last scan's result for up to {@link #THREAT_SCAN_INTERVAL_TICKS}, as long as it
     *  still cheaply checks out (alive, still in range) — only falls back to a real re-scan on
     *  schedule, or immediately if the cached threat goes stale early. See class javadoc. */
    @Nullable
    private Player scanForThreat(float range) {
        if (scanCooldown > 0) {
            scanCooldown--;
            // Round 5 residual fix (Hole (b), see class javadoc + threatCacheValid): a cached
            // NULL result is just as trustworthy for the cooldown window as a cached non-null one
            // — trust it here instead of falling through to a real scan every call. A cached
            // non-null threat that has died or left range is deliberately NOT trusted (falls
            // through below to force an immediate re-scan) — that early-invalidation behavior is
            // unchanged from before this fix.
            //
            // Round 5 residual fix (part (c), see class javadoc): a cached NULL is additionally
            // gated on range via threatCacheRange. LOAD-BEARING ASYMMETRY, do not "simplify" this
            // to a single <= or >= check in both directions — they mean different things here:
            //   - null cached from a WIDE scan (large threatCacheRange) safely answers a NARROWER
            //     query (small range): nothing was found even looking far, so nothing closer either.
            //   - null cached from a NARROW scan (small threatCacheRange) must NOT answer a WIDER
            //     query (large range): the narrow scan never looked past threatCacheRange, so it has
            //     no information about a player sitting just beyond it — e.g. a landed 2-block scan
            //     finding nobody says nothing about whether someone is standing 3 blocks away, which
            //     a subsequent airborne 4-block query needs to know.
            // Hence "range <= threatCacheRange", never the reverse and never a symmetric bound.
            if (threatCacheValid) {
                if (cachedThreat == null) {
                    if (range <= threatCacheRange) {
                        return null;
                    }
                    // range > threatCacheRange: the cached null does not cover this wider ask,
                    // fall through to a real re-scan below.
                } else if (cachedThreat.isAlive() && fly.distanceToSqr(cachedThreat) <= (double) range * range) {
                    return cachedThreat;
                }
                // else: cached non-null threat has died or left range — forces an immediate
                // re-scan below, unchanged from before this fix.
            }
        }
        scanCooldown = THREAT_SCAN_INTERVAL_TICKS;
        cachedThreat = findNearestThreat(range);
        threatCacheRange = range;
        threatCacheValid = true;
        return cachedThreat;
    }

    @Nullable
    private Player findNearestThreat(float range) {
        return fly.level().getNearestPlayer(fly.getX(), fly.getY(), fly.getZ(),
                range, EntitySelector.NO_CREATIVE_OR_SPECTATOR);
    }
}
