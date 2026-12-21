package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Cockroaches prefer dark places and must not sit around in the open sun during the day — the
 * reverse of a vanilla villager's night-time "find a building and hide" behaviour. Reimplemented
 * as a plain {@link Goal} (EntityCockroach is Goal-based, not Brain-based like the villager).
 *
 * <h3>Behaviour</h3>
 * <ul>
 *   <li><b>TIER 1 — buildings.</b> Like a villager seeking shelter, look for a door or trapdoor
 *       ({@link BlockTags#DOORS}/{@link BlockTags#TRAPDOORS}, wood and iron both) within the
 *       search radius and target a cell well past its covered/interior side (at least 2 blocks
 *       deep along the door's axis — see {@link #deeperInteriorTarget}, Fix 2b). A closed door the
 *       roach cannot squeeze past ({@link CockroachGapNavigation} excludes every door state from
 *       its gap/step squeeze logic — see that class's doc) is waited at from the exterior threshold
 *       cell until it opens or a path through exists; a closed trapdoor is already squeeze/step-
 *       passable today, so it is always targeted directly.</li>
 *   <li><b>TIER 2 — shade.</b> No usable door/trapdoor (or, while sun-exposed, no door beats the
 *       best shade found — see below): in gentle/night mode, sample random nearby spots (the
 *       vanilla {@code FleeSunGoal}/{@code AnimalAIFleeLight} idiom) and walk to the darkest one
 *       that cannot see the sky. In <b>sun-exposed mode</b> (full daylight with open sky directly
 *       overhead, {@link #isSunExposed}) this is instead a deterministic scan of the whole search
 *       box for the darkest reachable standable cell that cannot see the sky, memoised per 8-block
 *       region and shared across every roach in it (Fix 4c/A10) — "the darkest block in range", not
 *       a lucky random sample.</li>
 *   <li><b>TIER 3 — give up locally.</b> Gentle/night mode only: neither tier finds anything, so
 *       fall back to native Alex's Mobs AI (wander, etc.) and remember where the search failed, so
 *       it isn't re-run until the roach has moved {@link #REGION_GIVEUP_RADIUS} blocks away (or a
 *       long timeout passes). Sun-exposed mode never memoises a give-up (Fix 4b) — a failed roll
 *       just falls through to native AI for that one roll (Fix 4d); the short roll cadence plus the
 *       shared shade cache make retrying cheap.</li>
 * </ul>
 * In gentle/night mode, if the darkest spot found is no better than where the roach already
 * stands, it simply does nothing this roll — not a Tier-3 failure, just nothing to improve on
 * ({@code alreadyGoodEnough}, skipped in sun-exposed mode since standing in the sun is by
 * definition never "good enough").
 *
 * <h3>Doorways (Fix 2/A9)</h3>
 * All movement funnels through {@link #pathTo}, an accuracy-0 path (so "arrived" means actually
 * standing on the target block) with an explicit {@code canReach()}/{@code moveTo} check, instead
 * of the accuracy-1 {@code moveTo(x, y, z, speed)} overload that let a path ending anywhere within
 * one block of a doorway count as "arrived" while still standing in the door frame. A periodic
 * stuck-in-a-doorway check ({@link #tickReissueIfStuck}) re-issues the path if the roach is idle
 * and short of its target or literally overlapping a door block; after {@link #MAX_REISSUES}
 * failures the target is blacklisted for this roach for a while and the goal releases MOVE rather
 * than gluing the roach to an unreachable doorway forever. In sun-exposed mode specifically, the
 * goal does not consider itself finished purely because {@code canSeeSky} turned false — it also
 * requires the roach's bounding box to have cleared every door block and, if the target sat past a
 * door, that the roach actually reached the interior cell (see {@link #canContinueToUse}).
 *
 * <h3>Idle gating</h3>
 * Runs only when nothing more urgent claims the roach: held by a spider, burrowing/container
 * camping, population-exiled (native AM behaviour), fleeing bug pheromones, or already pursuing a
 * BB shelter/ootheca target ({@link CockroachShelterActivityState}) all veto a roll.
 *
 * <h3>Priority / interaction</h3>
 * Registered at {@code goalSelector} priority 5, strictly below (numerically) native
 * {@code RandomStrollGoal}(6), {@code LookAtPlayerGoal}(7) and {@code RandomLookAroundGoal}(8), so
 * {@code WrappedGoal}'s strictly-lower-priority interrupt rule lets this goal preempt idle
 * wandering exactly as sun-exposed pursuit is meant to. Priorities 0–4 (panic/breed/tempt/avoid)
 * always keep precedence, satisfying "not fleeing/breeding/eating" for free. Native
 * {@code AnimalAIFleeLight} — also registered at priority 5 by
 * {@code EntityCockroach.registerGoals()} — is removed by the same mixin injection that adds this
 * goal: a same-priority tie can never preempt either way ({@code WrappedGoal.canBeReplacedBy}
 * requires a strictly lower number), so whichever rolled true first would otherwise hold the MOVE
 * flag for its entire walk regardless of insertion order. This goal's Tier 2 fully supersedes that
 * native behaviour, so the native goal is dropped instead of left to race it.
 *
 * <h3>Performance</h3>
 * A swarm mob: all work is bounded per roll (never per tick), the door/trapdoor search and the
 * sun-exposed shade scan are each a single bounded volume scan memoised per region (shared across
 * every roach in that region), roll cadence uses game-time deadlines rather than per-tick counters
 * so a stale cooldown can't outlive a mode transition (A10), and idle rolls are throttled like
 * vanilla {@code RandomStrollGoal}'s interval outside sun-exposed mode.
 */
public class CockroachDarknessGuiderGoal extends Goal {

    // -- Roll cadence (game-time deadlines, not tick counters — A10) ----------------------------
    /** Gentle-bias cadence outside sun-exposed mode, cf. native RandomStrollGoal's interval of 80. */
    private static final int GENTLE_ROLL_INTERVAL = 200;
    /** Sun-exposed cadence — "constant pursuit" (Fix 4b). */
    private static final int SUN_EXPOSED_ROLL_INTERVAL = 5;
    /** Spreads a swarm's rolls across the cadence window instead of every roach in lockstep. */
    private static final int ROLL_STAGGER_MODULUS = 5;

    // -- Search radius -------------------------------------------------------------------------
    private static final int GENTLE_SEARCH_RADIUS_H = 12;
    private static final int GENTLE_SEARCH_RADIUS_V = 4;
    private static final int SUN_EXPOSED_SEARCH_RADIUS_H = 16;
    private static final int SUN_EXPOSED_SEARCH_RADIUS_V = 5;

    // -- Movement speed ------------------------------------------------------------------------
    private static final double GENTLE_SPEED = 1.0D;
    private static final double SUN_EXPOSED_SPEED = 1.3D;

    // -- Tier 2 (shade), gentle/night mode: random sampling --------------------------------------
    /** Random samples per roll, cf. vanilla FleeSunGoal's 10. */
    private static final int SHADE_SAMPLE_COUNT = 16;

    // -- Tier 2 (shade), sun-exposed mode: deterministic darkest-block scan (Fix 4c/A10) ---------
    /** 8-block cells, cf. the mixin's own LightShelterCache 8-block/shift-3 pattern. */
    private static final int SHADE_REGION_CACHE_CELL_SHIFT = 3;
    private static final int SHADE_REGION_CACHE_CELL_SIZE = 1 << SHADE_REGION_CACHE_CELL_SHIFT;
    private static final int SHADE_REGION_CACHE_TTL_TICKS = 60;
    /** Astra #1/#7: candidates are bucketed by raw brightness (0-15) rather than kept as one flat
     *  "darkest N overall" list — a single sealed dark room can otherwise fill that flat list
     *  entirely, permanently hiding reachable, merely-brighter shade elsewhere in the cell. */
    private static final int SHADE_BRIGHTNESS_LEVELS = 16;
    /** Candidates kept per brightness level, nearest the region cell's centre — up to
     *  {@link #SHADE_BRIGHTNESS_LEVELS} * this many (~120-128) candidates per cell in total. */
    private static final int SHADE_CANDIDATES_PER_BRIGHTNESS = 8;
    private static final int SHADE_REGION_CACHE_LIMIT = 512;
    /** At most this many reachability path-probes per roll. A failed probe blacklists that
     *  candidate (Astra #1/#8) — since every roll re-ranks the (blacklist-filtered) cell candidates
     *  from scratch, that candidate simply drops out of the ranking next time, paging through the
     *  cell's whole candidate list across rolls without ever rotating past a candidate that's still
     *  good. */
    private static final int SHADE_CANDIDATE_PROBE_LIMIT = 3;

    // -- Tier 3 (give up locally) — gentle/night mode only; sun-exposed never gives up (Fix 4b) --
    private static final int REGION_GIVEUP_RADIUS = 12;
    private static final long REGION_GIVEUP_TIMEOUT_TICKS = 4800L;

    // -- Tier 1 (doors/trapdoors) region memo ----------------------------------------------------
    private static final int DOOR_REGION_CACHE_TTL_TICKS = 100;
    /** 16-block cells, cf. the shade cache's own 8-block/shift-3 pattern. */
    private static final int DOOR_REGION_CACHE_CELL_SHIFT = 4;
    private static final int DOOR_REGION_CACHE_LIMIT = 512;
    /** How often a "waiting at the door crack" roach re-probes the remembered door. */
    private static final int DOOR_LINGER_RECHECK_INTERVAL = 40;
    /** Give up waiting at a closed door that never opens (or was never reached) after this long,
     *  so the goal can't glue a roach to a permanently-locked door forever; the next roll simply
     *  searches fresh (Tier 1 may re-find the same door and try again). */
    private static final long MAX_LINGER_TICKS = 1200L;
    /** Drift tolerance while re-walking to a remembered door threshold: 1.5 blocks, squared. */
    private static final double LINGER_DRIFT_TOLERANCE_SQR = 2.25D;

    // -- Doorway re-issue / give-up (Fix 2d, refined by A9) --------------------------------------
    /** How often the stuck-in-a-doorway check runs while actively moving (not lingering), and also
     *  the throttle on sun-exposed mode's idle "pick a fresh target without waiting for the next
     *  roll" retarget in {@link #tick()}. */
    private static final int REISSUE_INTERVAL_TICKS = 15;
    /** Also doubles (Astra #3) as the failed-reacquisition-attempt cap in
     *  {@link #reacquireSunExposedTarget}: the same "three strikes" rule, just counted across
     *  {@code canUse()}-less reacquisitions rather than across in-place path re-issues. */
    private static final int MAX_REISSUES = 3;
    /** How long a target that failed MAX_REISSUES times is avoided by this roach (A9). */
    private static final long TARGET_BLACKLIST_TICKS = 200L;
    /** Per-goal (per-roach) blacklist. Raised from A9's original 8 (Astra #1) so the sun-exposed
     *  shade scan's per-brightness-bucket candidates (up to ~120-128 per cell) have room to page
     *  through several failed probes across rolls without the sweep evicting still-relevant
     *  blacklist entries early. */
    private static final int TARGET_BLACKLIST_LIMIT = 32;
    /** "Arrived" tolerance shared by the stuck-in-doorway reissue check and the sun-mode
     *  door-crossing end condition (A9): within this many blocks horizontally... */
    private static final double ARRIVAL_TOLERANCE_HORIZONTAL = 0.75D;
    /** ...and this many vertically. */
    private static final double ARRIVAL_TOLERANCE_VERTICAL = 1.0D;

    private static final double PHEROMONE_CHECK_RADIUS = 8.0D;

    /** Shared across every cockroach — the whole point is one scan serves a whole swarm. Keyed by
     *  the actual {@link ServerLevel} instance (a {@link WeakHashMap}), not by dimension identity
     *  (Astra #9): a dimension {@link net.minecraft.resources.ResourceKey} is reused across worlds
     *  (e.g. closing and reopening a save), so keying by it let a closed world's stale, lower-
     *  game-time entries get served to the next world that reuses the same dimension key until they
     *  happened to expire. Keying by the level object instead means a closed world's entry becomes
     *  unreachable and is dropped whenever the GC reclaims that {@code ServerLevel} — no unload
     *  event subscription needed. */
    private static final Map<ServerLevel, Map<Long, DoorRegionCache>> DOOR_REGION_CACHE = new WeakHashMap<>();
    /** Shared across every cockroach, keyed per level (see {@link #DOOR_REGION_CACHE}'s Astra #9
     *  note) then by packed region-cell long (A10). */
    private static final Map<ServerLevel, Map<Long, ShadeRegionCache>> SHADE_REGION_CACHE = new WeakHashMap<>();

    private final EntityCockroach roach;

    /** Next game time this goal is even allowed to roll {@link #canUse()} (A10: a deadline, not a
     *  per-tick counter, so it survives being polled irregularly and can be reset outright on a
     *  mode transition). */
    private long nextRollGameTime = Long.MIN_VALUE;
    private boolean wasSunExposed;

    private double currentSpeed = GENTLE_SPEED;
    private boolean sunExposedRun;
    /** Whether the current {@link #moveTarget} sits on the far side of a door (Tier 1, door — not
     *  trapdoor, not shade) — feeds the sun-mode door-crossing end condition (A9). */
    private boolean throughDoor;

    /** Where {@link #start()} paths to right now (the interior cell, or the exterior threshold
     *  cell while lingering at a closed door). */
    private BlockPos moveTarget;
    /** Non-null only while lingering at a closed, currently-unreachable door. */
    private BlockPos pendingDoorPos;
    private BlockPos pendingDoorInterior;
    private boolean lingering;
    private int lingerRecheckCooldown;
    private long lingerStartTick;

    /** The {@link Path} this goal itself issued, if any — {@link #stop()} only cancels navigation
     *  it actually owns (A11), never a path some other goal/behaviour started after preempting us. */
    private Path issuedPath;
    private int reissueCount;
    private long nextReissueGameTime;
    /** Set once MAX_REISSUES is exhausted; {@link #canContinueToUse()} checks this first so the
     *  goal releases MOVE promptly instead of idling at a target it can no longer make progress on. */
    private boolean giveUp;
    /** Per-goal (this roach only) — targets that failed MAX_REISSUES times, avoided for a while. */
    private final Map<BlockPos, Long> blacklistedTargets = new HashMap<>();
    /** Astra #3: per-target failed-reacquisition-attempt counts, keyed by target pos, surviving
     *  across repeated {@link #reacquireSunExposedTarget} calls (a fresh target implicitly starts
     *  at 0 — absent from the map). Once a target hits {@link #MAX_REISSUES} failures it moves into
     *  {@link #blacklistedTargets} and is dropped from here. */
    private final Map<BlockPos, Integer> targetFailCounts = new HashMap<>();

    /** Origin of the most recent failed gentle/night search (Tier 3 give-up-locally memo). */
    private BlockPos regionGiveupOrigin;
    private long regionGiveupTick;

    public CockroachDarknessGuiderGoal(EntityCockroach roach) {
        this.roach = roach;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (!(this.roach.level() instanceof ServerLevel level)) {
            return false;
        }
        if (this.roach instanceof CockroachHeldState held && held.buildingbridges$isHeldBySpider()) {
            return false;
        }
        if (this.roach instanceof CockroachBurrowState burrow && burrow.buildingbridges$isBurrowing()) {
            return false;
        }
        // Same exemption the native AnimalAIFleeLight this goal replaces carried.
        if (this.roach.isBreaded()) {
            return false;
        }

        boolean sunExposed = isSunExposed(level, this.roach);
        long gameTime = level.getGameTime();
        if (sunExposed && !this.wasSunExposed) {
            // A10: a night cooldown of up to GENTLE_ROLL_INTERVAL ticks must not survive sunrise —
            // the very moment the roach becomes sun-exposed it's eligible to roll immediately.
            this.nextRollGameTime = gameTime;
        }
        this.wasSunExposed = sunExposed;
        if (gameTime < this.nextRollGameTime) {
            return false;
        }
        int interval = sunExposed ? SUN_EXPOSED_ROLL_INTERVAL : GENTLE_ROLL_INTERVAL;
        this.nextRollGameTime = gameTime + interval + (this.roach.getId() % ROLL_STAGGER_MODULUS);

        if (CockroachSwarmPressure.isExiled(level)) {
            return false;
        }
        if (this.roach instanceof CockroachShelterActivityState activity
                && activity.buildingbridges$isPursuingBbShelterOrSite()) {
            return false;
        }
        if (CockroachPheromoneHelper.findBugPheromoneSourceNearby(this.roach, PHEROMONE_CHECK_RADIUS) != null) {
            return false;
        }

        BlockPos here = this.roach.blockPosition();
        if (!sunExposed && this.regionGiveupOrigin != null) {
            if (here.distSqr(this.regionGiveupOrigin) < (double) REGION_GIVEUP_RADIUS * REGION_GIVEUP_RADIUS
                    && gameTime - this.regionGiveupTick < REGION_GIVEUP_TIMEOUT_TICKS) {
                return false;
            }
            this.regionGiveupOrigin = null;
        }

        ShelterCandidate found = findShelterTarget(level, sunExposed);
        if (found != null && isBlacklisted(found.moveTarget(), gameTime)) {
            found = null;
        }
        if (found == null) {
            // Gentle/night mode: remember where both tiers came up empty (Tier 3 style) and fall
            // through to native Alex's Mobs AI (wander etc.) for this roll. Sun-exposed mode never
            // memoises this (Fix 4b) — the short cadence plus the shared shade cache make retrying
            // every roll cheap (Fix 4d).
            if (!sunExposed) {
                this.regionGiveupOrigin = here.immutable();
                this.regionGiveupTick = gameTime;
            }
            return false;
        }

        if (!sunExposed) {
            BlockPos referenceTarget = found.pendingInterior() != null ? found.pendingInterior() : found.moveTarget();
            boolean alreadyGoodEnough = !level.canSeeSky(here)
                    && level.getMaxLocalRawBrightness(here) <= level.getMaxLocalRawBrightness(referenceTarget);
            if (alreadyGoodEnough) {
                // As dark as anything found — nothing to do, and NOT a failed search (don't memo it).
                return false;
            }
        }
        // Sun-exposed mode skips alreadyGoodEnough entirely (Fix 4b): standing where canSeeSky is
        // true is by construction never "good enough" — there is always somewhere darker to chase.

        this.moveTarget = found.moveTarget();
        this.pendingDoorPos = found.doorPos();
        this.pendingDoorInterior = found.pendingInterior();
        this.throughDoor = found.throughDoor();
        this.lingering = found.doorPos() != null;
        this.lingerRecheckCooldown = DOOR_LINGER_RECHECK_INTERVAL;
        this.lingerStartTick = gameTime;
        this.sunExposedRun = sunExposed;
        this.currentSpeed = sunExposed ? SUN_EXPOSED_SPEED : GENTLE_SPEED;
        this.reissueCount = 0;
        this.nextReissueGameTime = gameTime + REISSUE_INTERVAL_TICKS;
        this.giveUp = false;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (this.giveUp) {
            return false;
        }
        if (this.roach instanceof CockroachHeldState held && held.buildingbridges$isHeldBySpider()) {
            return false;
        }
        if (this.roach instanceof CockroachBurrowState burrow && burrow.buildingbridges$isBurrowing()) {
            return false;
        }
        if (!(this.roach.level() instanceof ServerLevel level) || CockroachSwarmPressure.isExiled(level)) {
            return false;
        }
        if (this.roach instanceof CockroachShelterActivityState activity
                && activity.buildingbridges$isPursuingBbShelterOrSite()) {
            return false;
        }
        if (CockroachPheromoneHelper.findBugPheromoneSourceNearby(this.roach, PHEROMONE_CHECK_RADIUS) != null) {
            return false;
        }
        if (this.lingering) {
            return level.getGameTime() - this.lingerStartTick <= MAX_LINGER_TICKS;
        }
        if (this.sunExposedRun) {
            // A9: sun-mode end requires ALL of — can no longer see sky, the roach's bounding box no
            // longer overlaps any door block, and (if this run's target sat past a door) it has
            // actually reached that interior target. Continue while any of those still fail.
            boolean stillExposed = level.canSeeSky(this.roach.blockPosition());
            boolean inDoorway = boundingBoxIntersectsDoor(this.roach);
            boolean crossedDoor = !this.throughDoor || this.moveTarget == null || hasReachedTarget(this.moveTarget);
            return stillExposed || inDoorway || !crossedDoor;
        }
        if (!this.roach.getNavigation().isDone()) {
            return true;
        }
        // Astra #5: gentle/night mode must survive the bounded doorway-retry window too, exactly
        // like sun-exposed mode — ending the instant navigation reports done, even while still short
        // of the target or literally standing in a door block, gave tickReissueIfStuck() no chance
        // to ever run again and repair the stall (the goal had already stopped by then).
        return this.moveTarget != null && stuckInDoorway(level) && this.reissueCount < MAX_REISSUES;
    }

    @Override
    public void start() {
        if (this.moveTarget == null) {
            return;
        }
        this.pathTo(this.moveTarget, this.currentSpeed);
    }

    @Override
    public void tick() {
        if (!(this.roach.level() instanceof ServerLevel level)) {
            return;
        }
        if (this.lingering) {
            tickLingering(level);
            return;
        }
        if (this.sunExposedRun && this.roach.getNavigation().isDone()
                && level.canSeeSky(this.roach.blockPosition())) {
            // Fix 4b: constant pursuit — arrived (or the path petered out) but still exposed, so
            // pick straight back up instead of waiting for the next canUse() roll. Throttled to the
            // same cadence as the reissue check rather than every tick.
            if (level.getGameTime() >= this.nextReissueGameTime) {
                this.nextReissueGameTime = level.getGameTime() + REISSUE_INTERVAL_TICKS;
                reacquireSunExposedTarget(level);
            }
            return;
        }
        tickReissueIfStuck(level);
    }

    @Override
    public void stop() {
        // A11 (scoped down from the wider "everything is a MOVE goal" refactor): only clear
        // navigation if it's still running the exact Path object this goal issued — otherwise this
        // goal's stop() would cancel movement some other goal/behaviour started after preempting it.
        if (this.issuedPath != null && this.roach.getNavigation().getPath() == this.issuedPath) {
            this.roach.getNavigation().stop();
        }
        this.moveTarget = null;
        this.pendingDoorPos = null;
        this.pendingDoorInterior = null;
        this.lingering = false;
        this.sunExposedRun = false;
        this.throughDoor = false;
        this.giveUp = false;
        this.issuedPath = null;
    }

    /** Fix 4a: sun-exposed mode replaces the old "potent mode". Full daylight (server-valid
     *  {@code level.isDay()}) AND the roach's own block can see the sky (sky light 15 there — one
     *  leaf or roof block overhead already ends this), not merely the block above it. */
    private static boolean isSunExposed(Level level, EntityCockroach roach) {
        return level.isDay() && level.canSeeSky(roach.blockPosition());
    }

    // ================================================================================
    //  Doorway movement — pathTo, stuck-in-doorway reissue, lingering, sun-mode reacquire
    // ================================================================================

    /** Every guider movement goes through here: an accuracy-0 path (Fix 2c — so "arrived" means
     *  actually standing on the target block, not merely within vanilla's default 1-block slop —
     *  see the class doc's doorway note) plus an explicit reachability check and a check of
     *  {@code moveTo}'s own boolean result (A9), since {@link net.minecraft.world.entity.ai.navigation.PathNavigation#moveTo(Path, double)}
     *  can silently no-op (e.g. a leashed mob). Remembers the issued {@link Path} for {@link #stop()}
     *  (A11). */
    private boolean pathTo(BlockPos target, double speed) {
        Path path = this.roach.getNavigation().createPath(target, 0);
        if (path == null || !path.canReach()) {
            this.issuedPath = null;
            return false;
        }
        boolean accepted = this.roach.getNavigation().moveTo(path, speed);
        this.issuedPath = accepted ? path : null;
        return accepted;
    }

    /** Fix 2d, refined by A9: every {@link #REISSUE_INTERVAL_TICKS} while actively moving (not
     *  lingering), re-issue the path if the roach is idle short of its target or is literally
     *  standing in a door block. After {@link #MAX_REISSUES} failures, blacklist the target for
     *  this roach and give up this run (releases MOVE) rather than gluing it to an unreachable
     *  doorway. */
    private void tickReissueIfStuck(ServerLevel level) {
        if (this.moveTarget == null) {
            return;
        }
        long gameTime = level.getGameTime();
        if (gameTime < this.nextReissueGameTime) {
            return;
        }
        this.nextReissueGameTime = gameTime + REISSUE_INTERVAL_TICKS;

        if (!stuckInDoorway(level)) {
            return;
        }
        if (this.reissueCount >= MAX_REISSUES) {
            blacklistTarget(this.moveTarget, gameTime);
            this.giveUp = true;
            return;
        }
        this.reissueCount++;
        this.pathTo(this.moveTarget, this.currentSpeed);
    }

    private boolean stuckInDoorway(ServerLevel level) {
        boolean idleShortOfTarget = this.roach.getNavigation().isDone() && !hasReachedTarget(this.moveTarget);
        return idleShortOfTarget || boundingBoxIntersectsDoor(this.roach);
    }

    /** Tier 1's original closed-door lingering wait, unchanged in spirit — re-probes the
     *  remembered door every {@link #DOOR_LINGER_RECHECK_INTERVAL} ticks and proceeds through once
     *  it's open or a path through now exists. Mode-agnostic: sun-exposed mode almost always
     *  prefers reachable shade over a locked door (see {@link #findShelterTarget}), but can still
     *  fall back to lingering when nothing else is available, and this behaves the same either way. */
    private void tickLingering(ServerLevel level) {
        if (this.pendingDoorPos == null || this.pendingDoorInterior == null) {
            this.lingering = false;
            return;
        }
        if (this.lingerRecheckCooldown-- > 0) {
            return;
        }
        this.lingerRecheckCooldown = DOOR_LINGER_RECHECK_INTERVAL;

        BlockState doorState = level.getBlockState(this.pendingDoorPos);
        boolean open = doorState.hasProperty(DoorBlock.OPEN) && doorState.getValue(DoorBlock.OPEN);
        if (!open) {
            Path path = this.roach.getNavigation().createPath(this.pendingDoorInterior, 0);
            open = path != null && path.canReach();
        }
        if (!open) {
            // Still shut — if the approach path failed or the roach got knocked off the threshold,
            // walk back to it rather than idling in the open until MAX_LINGER_TICKS runs out.
            if (this.moveTarget != null && this.roach.getNavigation().isDone()
                    && this.roach.blockPosition().distSqr(this.moveTarget) > LINGER_DRIFT_TOLERANCE_SQR) {
                this.pathTo(this.moveTarget, this.currentSpeed);
            }
            return;
        }

        // Door opened (or a path through now exists) — proceed inside and stop lingering.
        BlockPos interior = this.pendingDoorInterior;
        this.lingering = false;
        this.pendingDoorPos = null;
        this.pendingDoorInterior = null;
        this.moveTarget = interior;
        this.reissueCount = 0;
        this.nextReissueGameTime = level.getGameTime() + REISSUE_INTERVAL_TICKS;
        this.pathTo(interior, this.currentSpeed);
    }

    /** Fix 4b's "pick the next target in tick() instead of stopping": called when a sun-exposed run
     *  is idle (arrived or gave up) but the roach can still see the sky. Re-runs the same Tier 1 +
     *  Tier 2 search {@link #canUse()} would, so it stays cheap thanks to both tiers' caches.
     *  <p>Astra #3: being back here at all means the previous {@link #moveTarget} did not get the
     *  roach out of the sun, so it counts as one failed attempt against that target — tallied in
     *  {@link #targetFailCounts}, which survives across repeated reacquisitions (unlike
     *  {@link #reissueCount}, which this path never touches). After {@link #MAX_REISSUES} failures
     *  the target is blacklisted outright. If no replacement target exists at all, the stale target
     *  is never kept with the goal still running: {@link #moveTarget} is cleared and {@link #giveUp}
     *  is set so {@link #canContinueToUse()} releases MOVE on its very next check, instead of idling
     *  here forever re-trying a search that keeps coming up empty (e.g. the destination's roof was
     *  removed and nothing else in range is reachable). */
    private void reacquireSunExposedTarget(ServerLevel level) {
        long gameTime = level.getGameTime();
        if (this.moveTarget != null) {
            int fails = this.targetFailCounts.merge(this.moveTarget, 1, Integer::sum);
            if (fails >= MAX_REISSUES) {
                this.targetFailCounts.remove(this.moveTarget);
                blacklistTarget(this.moveTarget, gameTime);
            } else if (this.targetFailCounts.size() > TARGET_BLACKLIST_LIMIT) {
                this.targetFailCounts.clear();
            }
        }

        ShelterCandidate found = findShelterTarget(level, true);
        if (found != null && isBlacklisted(found.moveTarget(), gameTime)) {
            found = null;
        }
        if (found == null) {
            // Never keep a stale target with the goal running (Astra #3) — drop it and give up this
            // run; canContinueToUse()'s giveUp check releases MOVE promptly instead of idling here.
            this.moveTarget = null;
            this.giveUp = true;
            return;
        }
        this.moveTarget = found.moveTarget();
        this.pendingDoorPos = found.doorPos();
        this.pendingDoorInterior = found.pendingInterior();
        this.throughDoor = found.throughDoor();
        this.lingering = found.doorPos() != null;
        this.lingerRecheckCooldown = DOOR_LINGER_RECHECK_INTERVAL;
        this.lingerStartTick = gameTime;
        this.reissueCount = 0;
        this.nextReissueGameTime = gameTime + REISSUE_INTERVAL_TICKS;
        this.pathTo(this.moveTarget, this.currentSpeed);
    }

    /** Whether the roach's actual bounding box currently overlaps any door block — used by the
     *  sun-mode end condition (A9) and the stuck-in-doorway reissue check, so a roach that's mid-
     *  frame is never considered "done" purely because its feet's block already reads sky-clear. */
    private static boolean boundingBoxIntersectsDoor(EntityCockroach roach) {
        AABB box = roach.getBoundingBox();
        Level level = roach.level();
        int minX = Mth.floor(box.minX);
        int minY = Mth.floor(box.minY);
        int minZ = Mth.floor(box.minZ);
        int maxX = Mth.floor(box.maxX);
        int maxY = Mth.floor(box.maxY);
        int maxZ = Mth.floor(box.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (level.getBlockState(pos).is(BlockTags.DOORS)) {
                return true;
            }
        }
        return false;
    }

    /** A9's arrival check: within {@link #ARRIVAL_TOLERANCE_HORIZONTAL} blocks horizontally and
     *  {@link #ARRIVAL_TOLERANCE_VERTICAL} vertically of {@code target}'s centre. */
    private boolean hasReachedTarget(BlockPos target) {
        Vec3 pos = this.roach.position();
        double dx = pos.x - (target.getX() + 0.5D);
        double dz = pos.z - (target.getZ() + 0.5D);
        double horizontalDistSqr = dx * dx + dz * dz;
        double dy = pos.y - target.getY();
        return horizontalDistSqr <= ARRIVAL_TOLERANCE_HORIZONTAL * ARRIVAL_TOLERANCE_HORIZONTAL
                && Math.abs(dy) < ARRIVAL_TOLERANCE_VERTICAL;
    }

    private boolean isBlacklisted(BlockPos target, long gameTime) {
        Long until = this.blacklistedTargets.get(target);
        if (until == null) {
            return false;
        }
        if (until <= gameTime) {
            this.blacklistedTargets.remove(target);
            return false;
        }
        return true;
    }

    private void blacklistTarget(BlockPos target, long gameTime) {
        this.blacklistedTargets.put(target.immutable(), gameTime + TARGET_BLACKLIST_TICKS);
        if (this.blacklistedTargets.size() > TARGET_BLACKLIST_LIMIT) {
            this.blacklistedTargets.entrySet().removeIf(entry -> entry.getValue() <= gameTime);
        }
    }

    // ================================================================================
    //  Shelter search — Tier 1 (doors/trapdoors) then Tier 2 (shade)
    // ================================================================================

    private ShelterCandidate findShelterTarget(ServerLevel level, boolean sunExposed) {
        int radiusH = sunExposed ? SUN_EXPOSED_SEARCH_RADIUS_H : GENTLE_SEARCH_RADIUS_H;
        int radiusV = sunExposed ? SUN_EXPOSED_SEARCH_RADIUS_V : GENTLE_SEARCH_RADIUS_V;

        ShelterCandidate doorShelter = findDoorShelter(level, radiusH, radiusV);

        if (!sunExposed) {
            if (doorShelter != null) {
                return doorShelter;
            }
            BlockPos shade = findShadeTarget(level, radiusH, radiusV);
            return shade == null ? null : new ShelterCandidate(shade, null, null, false);
        }

        // Fix 4c: Tier 1 still runs first, but sun-exposed mode chooses between a reachable door
        // interior and the best shade candidate by brightness (darker wins), then distance — and
        // A9: prefer reachable shade over lingering at an unreachable closed door.
        boolean doorReachableNow = doorShelter != null && doorShelter.doorPos() == null;
        BlockPos shade = findSunExposedShadeCandidate(level, radiusH, radiusV);

        if (doorReachableNow && shade != null) {
            int doorLight = level.getMaxLocalRawBrightness(doorShelter.moveTarget());
            int shadeLight = level.getMaxLocalRawBrightness(shade);
            if (doorLight != shadeLight) {
                return doorLight < shadeLight ? doorShelter : new ShelterCandidate(shade, null, null, false);
            }
            BlockPos here = this.roach.blockPosition();
            return doorShelter.moveTarget().distSqr(here) <= shade.distSqr(here)
                    ? doorShelter
                    : new ShelterCandidate(shade, null, null, false);
        }
        if (doorReachableNow) {
            return doorShelter;
        }
        if (shade != null) {
            return new ShelterCandidate(shade, null, null, false);
        }
        // Nothing reachable but a lingering (closed/unreachable) door candidate, if Tier 1 found
        // one at all — better than nothing, capped by MAX_LINGER_TICKS either way.
        return doorShelter;
    }

    /** Tier 1: bounded, memoised per {@link #DOOR_REGION_CACHE_CELL_SHIFT}-block region — shared
     *  across every cockroach in that region, at most one fresh scan per region per TTL window. */
    private ShelterCandidate findDoorShelter(ServerLevel level, int radiusH, int radiusV) {
        BlockPos origin = this.roach.blockPosition();
        long regionKey = doorRegionCacheKey(origin);
        long gameTime = level.getGameTime();

        Map<Long, DoorRegionCache> levelCache = DOOR_REGION_CACHE.computeIfAbsent(level, key -> new HashMap<>());
        DoorRegionCache cached = levelCache.get(regionKey);
        BlockPos doorPos;
        boolean isTrapdoor;
        if (cached != null && cached.expiresAt() > gameTime) {
            doorPos = cached.doorPos();
            isTrapdoor = cached.isTrapdoor();
        } else {
            DoorScanResult scan = scanForDoor(level, origin, radiusH, radiusV);
            doorPos = scan == null ? null : scan.pos();
            isTrapdoor = scan != null && scan.isTrapdoor();
            levelCache.put(regionKey, new DoorRegionCache(gameTime + DOOR_REGION_CACHE_TTL_TICKS, doorPos, isTrapdoor));
            if (levelCache.size() > DOOR_REGION_CACHE_LIMIT) {
                levelCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= gameTime);
                if (levelCache.size() > DOOR_REGION_CACHE_LIMIT) {
                    // Astra #10: fresh entries alone can still be over the cap after the expiry
                    // sweep — clear the level's whole cache rather than let it grow unbounded.
                    levelCache.clear();
                }
            }
        }

        if (doorPos == null) {
            return null;
        }
        // Re-validate every time, cached or fresh — the door may have been broken, opened, or
        // closed since it was memoised (Astra #2 also adds a reachability path probe here now, so
        // this is no longer just a handful of block reads).
        return isTrapdoor ? buildTrapdoorCandidate(level, doorPos) : buildDoorCandidate(level, doorPos);
    }

    private DoorScanResult scanForDoor(ServerLevel level, BlockPos origin, int radiusH, int radiusV) {
        BlockPos best = null;
        boolean bestIsTrapdoor = false;
        int bestScore = Integer.MIN_VALUE;

        for (BlockPos candidate : BlockPos.betweenClosed(
                origin.offset(-radiusH, -radiusV, -radiusH),
                origin.offset(radiusH, radiusV, radiusH))) {
            BlockState state = level.getBlockState(candidate);
            if (state.is(BlockTags.DOORS)) {
                if (state.hasProperty(DoorBlock.HALF) && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
                    continue; // the lower half (also within the scan volume) is the canonical hit
                }
                DoorSides sides = doorInteriorExterior(level, candidate, state);
                if (sides == null) {
                    continue;
                }
                int score = shelterScore(level, candidate, sides.interior(), origin);
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate.immutable();
                    bestIsTrapdoor = false;
                }
            } else if (state.is(BlockTags.TRAPDOORS)) {
                BlockPos interior = trapdoorInteriorCell(level, candidate);
                if (interior == null) {
                    continue;
                }
                int score = shelterScore(level, candidate, interior, origin);
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate.immutable();
                    bestIsTrapdoor = true;
                }
            }
        }
        return best == null ? null : new DoorScanResult(best, bestIsTrapdoor);
    }

    /** Astra #2: a door/trapdoor candidate only enters the reachable comparison in
     *  {@link #findShelterTarget} (i.e. is treated as "reachable now", {@code doorPos() == null})
     *  once an accuracy-0 path to its interior actually {@code canReach()} — never on the door's
     *  {@code OPEN} property alone. Previously an open door's interior was assumed reachable with no
     *  probe at all, so an inaccessible-but-open doorway (e.g. blocked from this side) could beat
     *  verified reachable shade and then fail in {@link #pathTo}. A closed door that still fails the
     *  probe keeps the existing lingering wait (only reached in {@link #findShelterTarget} when no
     *  reachable shade exists either); an open door that fails it is simply dropped (returns
     *  {@code null}) in favour of shade — there is nothing to linger for. */
    private ShelterCandidate buildDoorCandidate(ServerLevel level, BlockPos doorPos) {
        BlockState state = level.getBlockState(doorPos);
        if (!state.is(BlockTags.DOORS)) {
            return null; // broken/changed since it was found or memoised
        }
        DoorSides sides = doorInteriorExterior(level, doorPos, state);
        if (sides == null) {
            return null;
        }

        // A closed door is 100% impassable to the shared cockroach node evaluator today
        // (CockroachGapNavigation excludes every door state from its gap/step squeeze logic —
        // Fix 2a — and the evaluator never sets canOpenDoors), but an alternate route to the same
        // interior cell may still exist either way, so probe unconditionally rather than trusting
        // the OPEN property.
        Path path = this.roach.getNavigation().createPath(sides.interior(), 0);
        boolean reachable = path != null && path.canReach();
        if (reachable) {
            return new ShelterCandidate(sides.interior(), null, null, true);
        }

        boolean open = state.hasProperty(DoorBlock.OPEN) && state.getValue(DoorBlock.OPEN);
        if (!open) {
            // Closed and unreachable — wait at the threshold; tickLingering() re-probes this door.
            return new ShelterCandidate(sides.exterior(), doorPos.immutable(), sides.interior(), true);
        }
        // Open but unreachable (Astra #2) — drop it rather than lingering at a door that isn't the
        // obstruction; findShelterTarget falls through to shade instead.
        return null;
    }

    /** Astra #2: same reachability gate as {@link #buildDoorCandidate} — a trapdoor is already
     *  squeeze/step-passable in every state, so there's no lingering fallback for it at all; an
     *  unreachable interior (blocked by something other than the trapdoor itself) simply drops the
     *  candidate in favour of shade. */
    private ShelterCandidate buildTrapdoorCandidate(ServerLevel level, BlockPos trapdoorPos) {
        BlockState state = level.getBlockState(trapdoorPos);
        if (!state.is(BlockTags.TRAPDOORS)) {
            return null;
        }
        // Every trapdoor state — open or closed, either half — is already navigable via the
        // shared gap/step squeeze logic, so there is no closed-state special case here at all.
        BlockPos interior = trapdoorInteriorCell(level, trapdoorPos);
        if (interior == null) {
            return null;
        }
        Path path = this.roach.getNavigation().createPath(interior, 0);
        return path != null && path.canReach() ? new ShelterCandidate(interior, null, null, false) : null;
    }

    /** Which horizontal neighbour of a (lower-half) door is the sheltered "interior" side and which
     *  is the open "exterior" threshold — by standability, then by which side is covered/darker —
     *  and, along the interior side, how deep past the door the actual target sits
     *  ({@link #deeperInteriorTarget}, Fix 2b). {@code null} when neither side is a real usable
     *  doorway (both open sky, or either side unstandable — e.g. a lone door in a field). */
    private static DoorSides doorInteriorExterior(Level level, BlockPos doorBase, BlockState state) {
        Direction facing = state.getValue(DoorBlock.FACING);
        BlockPos sideA = doorBase.relative(facing);
        BlockPos sideB = doorBase.relative(facing.getOpposite());
        if (!isStandable(level, sideA) || !isStandable(level, sideB)) {
            return null;
        }

        boolean aSky = level.canSeeSky(sideA);
        boolean bSky = level.canSeeSky(sideB);
        if (aSky && bSky) {
            return null;
        }

        Direction towardInterior;
        BlockPos exterior;
        BlockPos depth1;
        if (aSky) {
            towardInterior = facing.getOpposite();
            exterior = sideA;
            depth1 = sideB;
        } else if (bSky) {
            towardInterior = facing;
            exterior = sideB;
            depth1 = sideA;
        } else if (level.getMaxLocalRawBrightness(sideA) <= level.getMaxLocalRawBrightness(sideB)) {
            // Neither side sees the sky (an interior/tunnel doorway) — prefer the darker as interior.
            towardInterior = facing;
            exterior = sideB;
            depth1 = sideA;
        } else {
            towardInterior = facing.getOpposite();
            exterior = sideA;
            depth1 = sideB;
        }

        BlockPos interior = deeperInteriorTarget(level, doorBase, towardInterior, depth1);
        return new DoorSides(interior, exterior);
    }

    /** Fix 2b: prefer a cell at least 2 blocks past the door (so the roach fully clears the frame
     *  before the goal considers it "inside") — depth 2 then depth 3 along the door's axis, the
     *  darker of the two if both qualify (standable + not sky-visible). Depth 1 (the immediate
     *  neighbour, the old target) is only a fallback when neither deeper cell qualifies, e.g. a
     *  doorway opening straight onto a 1-deep alcove. */
    private static BlockPos deeperInteriorTarget(Level level, BlockPos doorBase, Direction towardInterior, BlockPos depth1) {
        BlockPos depth2 = doorBase.relative(towardInterior, 2);
        BlockPos depth3 = doorBase.relative(towardInterior, 3);
        boolean ok2 = isStandable(level, depth2) && !level.canSeeSky(depth2);
        boolean ok3 = isStandable(level, depth3) && !level.canSeeSky(depth3);
        if (ok2 && ok3) {
            return level.getMaxLocalRawBrightness(depth2) <= level.getMaxLocalRawBrightness(depth3) ? depth2 : depth3;
        }
        if (ok2) {
            return depth2;
        }
        if (ok3) {
            return depth3;
        }
        return depth1;
    }

    /** Darkest standable, sky-covered cell directly above or below a trapdoor. */
    private static BlockPos trapdoorInteriorCell(Level level, BlockPos pos) {
        BlockPos best = null;
        int bestLight = Integer.MAX_VALUE;
        for (BlockPos candidate : new BlockPos[] {pos.above(), pos.below()}) {
            if (level.canSeeSky(candidate) || !isStandable(level, candidate)) {
                continue;
            }
            int light = level.getMaxLocalRawBrightness(candidate);
            if (light < bestLight) {
                bestLight = light;
                best = candidate.immutable();
            }
        }
        return best;
    }

    private static int shelterScore(Level level, BlockPos doorPos, BlockPos interior, BlockPos origin) {
        int darkness = 15 - level.getMaxLocalRawBrightness(interior);
        int distSqr = (int) doorPos.distSqr(origin);
        return darkness * 20 - distSqr;
    }

    // ================================================================================
    //  Tier 2, gentle/night mode — shade (zombie/skeleton FleeSunGoal logic)
    // ================================================================================

    private BlockPos findShadeTarget(ServerLevel level, int radiusH, int radiusV) {
        RandomSource random = this.roach.getRandom();
        BlockPos origin = this.roach.blockPosition();
        int currentLight = level.getMaxLocalRawBrightness(origin);

        BlockPos best = null;
        int bestLight = currentLight; // must end up strictly darker than the current spot
        for (int i = 0; i < SHADE_SAMPLE_COUNT; i++) {
            BlockPos candidate = origin.offset(
                    random.nextInt(radiusH * 2 + 1) - radiusH,
                    random.nextInt(radiusV * 2 + 1) - radiusV,
                    random.nextInt(radiusH * 2 + 1) - radiusH);
            // Astra #10: cheapest checks first — collision/fluid (isStandable) before the light read.
            if (!isStandable(level, candidate) || level.canSeeSky(candidate)) {
                continue;
            }
            int light = level.getMaxLocalRawBrightness(candidate);
            if (light < bestLight) {
                bestLight = light;
                best = candidate.immutable();
            }
        }
        return best;
    }

    // ================================================================================
    //  Tier 2, sun-exposed mode — deterministic darkest-block scan (Fix 4c/A10)
    // ================================================================================

    /** Fetches (or scans) this roach's 8-block cell's shared, brightness-bucketed candidate list
     *  (up to {@link #SHADE_BRIGHTNESS_LEVELS} * {@link #SHADE_CANDIDATES_PER_BRIGHTNESS}
     *  candidates, each with its brightness precomputed once at scan time), then narrows it down to
     *  THIS roach's own actual search box (Astra #7 — the shared cell-wide scan can otherwise offer
     *  candidates well beyond this roach's own radius), drops this goal's blacklisted candidates,
     *  ranks the rest by (brightness ascending, distance to this roach ascending), revalidates each
     *  (still standable, still can't see sky — the cell's scan can be up to
     *  {@link #SHADE_REGION_CACHE_TTL_TICKS} stale) and probes at most
     *  {@link #SHADE_CANDIDATE_PROBE_LIMIT} of them with an accuracy-0 {@code canReach()} path.
     *  <p>Astra #1/#8: a probe that fails blacklists that candidate rather than rotating an index
     *  past it — every call re-ranks from scratch and simply skips blacklisted entries, so a failed
     *  candidate pages out on its own (across rolls, the cell's whole candidate list gets tried a
     *  few at a time) while a candidate that's still reachable is never skipped just because it was
     *  already picked once; a successful probe is returned immediately, without touching rank or
     *  blacklist for anything else. */
    private BlockPos findSunExposedShadeCandidate(ServerLevel level, int radiusH, int radiusV) {
        BlockPos origin = this.roach.blockPosition();
        List<ShadeCandidate> cellCandidates = shadeCandidatesForCell(level, shadeCellKey(origin), radiusH, radiusV);
        if (cellCandidates.isEmpty()) {
            return null;
        }

        long gameTime = level.getGameTime();
        List<ShadeCandidate> inRange = new ArrayList<>();
        for (ShadeCandidate candidate : cellCandidates) {
            BlockPos pos = candidate.pos();
            if (Math.abs(pos.getX() - origin.getX()) > radiusH
                    || Math.abs(pos.getZ() - origin.getZ()) > radiusH
                    || Math.abs(pos.getY() - origin.getY()) > radiusV) {
                continue; // outside THIS roach's own search box (Astra #7)
            }
            if (isBlacklisted(pos, gameTime)) {
                continue;
            }
            inRange.add(candidate);
        }
        if (inRange.isEmpty()) {
            return null;
        }
        inRange.sort(Comparator.<ShadeCandidate>comparingInt(ShadeCandidate::brightness)
                .thenComparingDouble(candidate -> candidate.pos().distSqr(origin)));

        int probesUsed = 0;
        for (ShadeCandidate candidate : inRange) {
            if (probesUsed >= SHADE_CANDIDATE_PROBE_LIMIT) {
                break;
            }
            BlockPos pos = candidate.pos();
            // Revalidate (A10): the region cell's scan can be up to TTL-ticks stale. Cheapest
            // checks first (Astra #10) — collision/fluid (isStandable) before the light read.
            if (!isStandable(level, pos) || level.canSeeSky(pos)) {
                continue;
            }
            probesUsed++;
            Path path = this.roach.getNavigation().createPath(pos, 0);
            if (path != null && path.canReach()) {
                return pos;
            }
            // Astra #1/#8: blacklist the failed candidate so the next roll's re-rank pages past it
            // to the next-best one instead of retrying (or rotating past) the same unreachable cell.
            blacklistTarget(pos, gameTime);
        }
        return null;
    }

    private static List<ShadeCandidate> shadeCandidatesForCell(ServerLevel level, long cellKey, int radiusH, int radiusV) {
        long gameTime = level.getGameTime();
        Map<Long, ShadeRegionCache> levelCache = SHADE_REGION_CACHE.computeIfAbsent(level, key -> new HashMap<>());
        ShadeRegionCache cached = levelCache.get(cellKey);
        if (cached != null && cached.expiresAt() > gameTime) {
            return cached.candidates();
        }

        List<ShadeCandidate> scanned = scanShadeCandidates(level, shadeCellOrigin(cellKey), radiusH, radiusV, gameTime);
        levelCache.put(cellKey, new ShadeRegionCache(gameTime + SHADE_REGION_CACHE_TTL_TICKS, scanned));
        if (levelCache.size() > SHADE_REGION_CACHE_LIMIT) {
            levelCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= gameTime);
            if (levelCache.size() > SHADE_REGION_CACHE_LIMIT) {
                // Astra #10: fresh entries alone can still be over the cap after the expiry sweep —
                // clear the level's whole cache rather than let it grow unbounded; the next miss
                // simply rescans (cheap, memoised again immediately).
                levelCache.clear();
            }
        }
        return scanned;
    }

    /** A10: "a cell's scan covers the cell +/- search radius so every roach in the cell is
     *  served" — the scanned volume is the whole 8-block cell expanded by the search radius, not
     *  just a radius around one roach, so the memoised result is valid for any roach standing
     *  anywhere in the cell (each roach then narrows it to its own box in
     *  {@link #findSunExposedShadeCandidate}, Astra #7).
     *  <p>Astra #1/#7/#8: bucketed by raw brightness (0-15) rather than one flat "darkest N
     *  overall" list — a single sealed dark room can otherwise fill a flat list entirely, hiding
     *  reachable, merely-brighter shade elsewhere in the cell from ever being considered. Each
     *  bucket keeps up to {@link #SHADE_CANDIDATES_PER_BRIGHTNESS} candidates nearest the cell's
     *  centre; brightness is computed once here and carried on the {@link ShadeCandidate} record so
     *  {@link #findSunExposedShadeCandidate} never has to re-read it. */
    private static List<ShadeCandidate> scanShadeCandidates(ServerLevel level, BlockPos cellOrigin, int radiusH, int radiusV,
            long gameTime) {
        BlockPos cellCenter = cellOrigin.offset(
                SHADE_REGION_CACHE_CELL_SIZE / 2, SHADE_REGION_CACHE_CELL_SIZE / 2, SHADE_REGION_CACHE_CELL_SIZE / 2);
        BlockPos scanMin = cellOrigin.offset(-radiusH, -radiusV, -radiusH);
        BlockPos scanMax = cellOrigin.offset(
                SHADE_REGION_CACHE_CELL_SIZE - 1 + radiusH,
                SHADE_REGION_CACHE_CELL_SIZE - 1 + radiusV,
                SHADE_REGION_CACHE_CELL_SIZE - 1 + radiusH);

        List<List<BlockPos>> byBrightness = new ArrayList<>(SHADE_BRIGHTNESS_LEVELS);
        for (int i = 0; i < SHADE_BRIGHTNESS_LEVELS; i++) {
            byBrightness.add(null);
        }
        for (BlockPos candidate : BlockPos.betweenClosed(scanMin, scanMax)) {
            // A10/Astra #10: skip unloaded chunks rather than forcing/misreading them, and check
            // collision/fluid (isStandable) before the light read.
            if (!level.hasChunkAt(candidate) || !isStandable(level, candidate) || level.canSeeSky(candidate)) {
                continue;
            }
            int brightness = Mth.clamp(level.getMaxLocalRawBrightness(candidate), 0, SHADE_BRIGHTNESS_LEVELS - 1);
            List<BlockPos> bucket = byBrightness.get(brightness);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byBrightness.set(brightness, bucket);
            }
            bucket.add(candidate.immutable());
        }

        List<ShadeCandidate> ranked = new ArrayList<>();
        for (int brightness = 0; brightness < SHADE_BRIGHTNESS_LEVELS; brightness++) {
            List<BlockPos> bucket = byBrightness.get(brightness);
            if (bucket == null) {
                continue;
            }
            if (bucket.size() > SHADE_CANDIDATES_PER_BRIGHTNESS) {
                // Page through the whole bucket across cache rebuilds instead of always keeping the
                // same eight: a fixed window let eight unreachable cells hide reachable shade of the
                // same brightness forever. Each rebuild (every SHADE_REGION_CACHE_TTL_TICKS) takes
                // the next window of the distance-sorted bucket.
                bucket.sort(Comparator.comparingDouble(pos -> pos.distSqr(cellCenter)));
                int windows = (bucket.size() + SHADE_CANDIDATES_PER_BRIGHTNESS - 1) / SHADE_CANDIDATES_PER_BRIGHTNESS;
                int start = (int) ((gameTime / SHADE_REGION_CACHE_TTL_TICKS) % windows) * SHADE_CANDIDATES_PER_BRIGHTNESS;
                bucket = bucket.subList(start, Math.min(start + SHADE_CANDIDATES_PER_BRIGHTNESS, bucket.size()));
            }
            for (BlockPos pos : bucket) {
                ranked.add(new ShadeCandidate(pos, brightness));
            }
        }
        return ranked;
    }

    private static long shadeCellKey(BlockPos pos) {
        return BlockPos.asLong(
                pos.getX() >> SHADE_REGION_CACHE_CELL_SHIFT,
                pos.getY() >> SHADE_REGION_CACHE_CELL_SHIFT,
                pos.getZ() >> SHADE_REGION_CACHE_CELL_SHIFT);
    }

    private static BlockPos shadeCellOrigin(long cellKey) {
        BlockPos cell = BlockPos.of(cellKey);
        return new BlockPos(
                cell.getX() << SHADE_REGION_CACHE_CELL_SHIFT,
                cell.getY() << SHADE_REGION_CACHE_CELL_SHIFT,
                cell.getZ() << SHADE_REGION_CACHE_CELL_SHIFT);
    }

    // ================================================================================
    //  Shared helpers
    // ================================================================================

    private static boolean isStandable(Level level, BlockPos pos) {
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        return state.getCollisionShape(level, pos).isEmpty()
                && above.getCollisionShape(level, pos.above()).isEmpty()
                && below.isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Astra #9: packed as a {@code long} (cf. {@link #shadeCellKey}) rather than a dimension-
     *  qualified {@code String} — the outer {@link #DOOR_REGION_CACHE} map is now keyed by the
     *  actual {@link ServerLevel} instance, so this only needs to disambiguate cells within one
     *  level's cache, not across levels/dimensions any more. */
    private static long doorRegionCacheKey(BlockPos pos) {
        return BlockPos.asLong(
                pos.getX() >> DOOR_REGION_CACHE_CELL_SHIFT,
                pos.getY() >> DOOR_REGION_CACHE_CELL_SHIFT,
                pos.getZ() >> DOOR_REGION_CACHE_CELL_SHIFT);
    }

    private record DoorSides(BlockPos interior, BlockPos exterior) {}

    private record DoorScanResult(BlockPos pos, boolean isTrapdoor) {}

    private record DoorRegionCache(long expiresAt, BlockPos doorPos, boolean isTrapdoor) {}

    private record ShadeRegionCache(long expiresAt, List<ShadeCandidate> candidates) {}

    /** A shade candidate cell with its raw brightness (0-15) precomputed once at scan time (Astra
     *  #10), so re-ranking a cell's candidates for a different roach each roll never re-reads it. */
    private record ShadeCandidate(BlockPos pos, int brightness) {}

    /** @param moveTarget      where {@link #start()} paths to right now.
     *  @param doorPos         non-null only when waiting at a closed door's threshold.
     *  @param pendingInterior non-null only alongside {@code doorPos} — the door's far side,
     *                         targeted once the lingering re-probe finds it open/reachable.
     *  @param throughDoor     true when this candidate came from a door (not a trapdoor, not
     *                         shade) — feeds the sun-mode door-crossing end condition (A9). */
    private record ShelterCandidate(BlockPos moveTarget, BlockPos doorPos, BlockPos pendingInterior, boolean throughDoor) {}
}
