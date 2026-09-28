package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Wall-climb target search for {@link CockroachWallClimbGoal} — plan §1 Feature 5 / §4.4, extended
 * by the 2026-09-27 fix pass (FIX-PLAN §1.3) with a wall-perch candidate alongside the original
 * mantle-only one, and by the Sol (GPT-5.6) climb-design consult's concrete corrections (numbered
 * below as "Sol #n", `SOL-CLIMB-CONSULT.md`). Pure static helper, server-only, allocation-light.
 * Borrows {@code BetterWallClimberNavigation}'s idea of "keep steering after the ground path ends"
 * only for the goal's own APPROACH phase (a plain {@code MoveControl} nudge, not a navigation
 * subclass); this class only ever answers the "where, which face, how high, mantle or perch"
 * question via the roach's REAL {@link CockroachGapNavigation} (never a standalone navigator —
 * there is no flying-style navigator to keep here, unlike flight's D8).
 *
 * <p><b>Probe budgets</b>: {@link #find} caps the two genuinely expensive operations per call — a
 * real {@code createPath} ground probe ({@value #MAX_GROUND_PROBES}, plan's "max 3 ground-path
 * probes per call") and a live-entity occupancy query for a perch candidate
 * ({@value #MAX_OCCUPANCY_QUERIES}). Sol #1: the base-cell scan itself is no longer sliced down to
 * a flat cell-count cap before any wall/standable check runs — see {@link #nearestBaseCells}.
 */
final class CockroachWallClimbPathing {

    /** Real ground-path probes ({@code createPath}) spent per {@link #find} call (plan §4.4 "max 3
     *  ground-path probes per call"). */
    private static final int MAX_GROUND_PROBES = 3;
    /** Live-{@code EntityCockroach}-in-CLIMB occupancy queries spent per {@link #find} call (plan
     *  §1.3 item 2 "Occupancy"), so 100 roaches searching at once can't turn "is this wall column
     *  free" into an unbounded number of AABB entity scans. */
    private static final int MAX_OCCUPANCY_QUERIES = 8;
    /** Base-cell scan window: {@code dy} offsets tried per {@code (dx, dz)}, plan §4.4 "dy ∈
     *  [-1, 1]" — same level first, then down, then up. */
    private static final int[] BASE_DY_OFFSETS = {0, -1, 1};

    /** {@link #stillAttached}'s wall probe sits this far past the roach's own half-width (plan
     *  §1.3 item 5: widened from 0.05 to 0.15 so the probe sits solidly inside the wall block —
     *  0.15 inside it for a bbox half-width of 0.2 — and a small entity-crowd shove off the face
     *  doesn't false-read as "detached" before the wall re-press corrects it). */
    private static final double ATTACH_PROBE_MARGIN = 0.15D;
    private static final double ATTACH_PROBE_Y_OFFSET = 0.15D;

    /** {@link #find}'s own cost model constant: the "+1" in {@code climbRoute = dist_h + H + 1}
     *  (plan §4.4 "Cost"), the mantle's own extra step beyond the raw ascent height. */
    private static final double CLIMB_ROUTE_MANTLE_STEP = 1.0D;

    /** Perch candidate geometry (plan §1.3 item 2): the lowest feet height a perch will ever sit
     *  at above the base cell's standable surface. */
    private static final double PERCH_MIN_FEET_HEIGHT = 1.0D;
    /** Perch candidate geometry: how much of the wall's climbable run above the perch's feet must
     *  stay clear (antennae/head render extent), so {@code maxFeet = min(climbMaxHeight, run -
     *  PERCH_TOP_CLEARANCE)}. */
    private static final double PERCH_TOP_CLEARANCE = 1.0D;
    /** {@link #revalidate}'s tolerance when checking the plan's already-rolled perch feet height
     *  is still within the (possibly shrunk) current perch range. */
    private static final double PERCH_REVALIDATE_TOLERANCE = 0.01D;

    /** {@link #standableSurfaceY}'s cutoff (2026-09-27 fix pass F3, Sol #3) for how tall a
     *  low-profile block occupying the base cell's own lower sliver — a carpet, snow layer or
     *  bottom slab — may be and still count as standable ground in its own cell, rather than
     *  falling back to the (wrong) cell above it. */
    private static final double STANDABLE_LOW_PROFILE_MAX_Y = 0.5D;

    /** Restates {@code CockroachWallClimbGoal.APPROACH_TIMEOUT_TICKS}, which is private to that
     *  class, for {@link #reservationLifetimeTicks} (2026-09-27 fix pass F2) — keep the two in
     *  sync if either changes. */
    private static final long APPROACH_TIMEOUT_TICKS_FOR_EXPIRY = 100L;

    /** Per-level reservation map for {@link #reserveColumn}/{@link #releaseColumn} — Sol #4,
     *  widened by the 2026-09-27 fix pass (F2) from a plain {@code Set<ColumnKey>} to a map of
     *  each reserved column to the game time its reservation expires at, so a leaked reservation
     *  (see {@link #reservationLifetimeTicks}) eventually reads as free again on its own. */
    private static final Map<ServerLevel, Map<ColumnKey, Long>> RESERVED_COLUMNS = new WeakHashMap<>();

    private CockroachWallClimbPathing() {
    }

    /** Which geometry a {@link ClimbPlan} resolved to (plan §1.3 item 4). A mantle keeps the
     *  original up-and-over behaviour; a perch clings partway up the wall, holds, then climbs back
     *  down (FD1 — supersedes plan D10's "climb up only" for perches specifically; mantle climbs
     *  stay up-only). */
    enum ClimbKind {
        MANTLE,
        PERCH
    }

    /** One reserved wall column, held from a successful {@code CockroachWallClimbGoal#start()}
     *  until its {@code stop()} (Sol #4) — keyed on the same {@code (base, face)} pair {@link #find}
     *  searches on, since a level only ever has one {@link CockroachWallClimbPathing} in play per
     *  dimension. */
    private record ColumnKey(BlockPos base, Direction face) {
    }

    /**
     * A survivor: {@code base} is the standable ground cell to approach (at feet height
     * {@code baseFeetY} — Sol #3, not necessarily {@code base.getY()} once carpets/slabs are
     * accepted), {@code face} points from {@code base} INTO the climbed wall, {@code height} is the
     * climbable run (plan's {@code H}), {@code approachPath} is the already-probed REAL ground path
     * to {@code base} ({@code null} only when {@code base} is the roach's own current cell). For a
     * {@code MANTLE}, {@code top} is the empty, non-sun-exposed cell to mantle onto and the perch
     * fields are unused (all zero); for a {@code PERCH}, {@code top} is {@code null} and
     * {@code perchFeetY}/{@code perchMinFeetY}/{@code perchMaxFeetY} are absolute world Y values.
     */
    record ClimbPlan(BlockPos base, Direction face, int height, @Nullable BlockPos top,
                      @Nullable Path approachPath, ClimbKind kind, double baseFeetY,
                      double perchFeetY, double perchMinFeetY, double perchMaxFeetY) {
    }

    /**
     * Plan §4.4 "Pathing class", extended by FIX-PLAN §1.3. Scans standable base cells around
     * {@code roach} nearest-first (Sol #1: every cell within {@code climbSearchRadius}, not a
     * pre-sliced cap — see {@link #nearestBaseCells}), and for each, every horizontal wall
     * direction: a mantle candidate (today's up-and-over rules, unchanged) if the wall qualifies,
     * else a perch candidate (plan §1.3 item 2) if the wall is at least 2 tall. Within one base
     * cell, a face that yields a mantle wins over one that only yields a perch (plan §1.3 item 3),
     * so mantle candidates are tried across every face first. Returns the first overall survivor,
     * or {@code null} if none is found within the ground-probe and occupancy-query budgets.
     * 2026-09-27 user light rule: the base cell (checked once per base cell, face-independent) and
     * the mantle top / perch position (checked per face candidate in {@link #findFaceCandidate})
     * must each be strictly below {@link CockroachAltLocomotion#ALT_START_MAX_LIGHT_EXCLUSIVE} —
     * the roach's own light is separately covered by {@link CockroachAltLocomotion#canStartAltWander}.
     */
    @Nullable
    static ClimbPlan find(EntityCockroach roach) {
        Level level = roach.level();
        if (!(level instanceof ServerLevel serverLevel)) {
            return null;
        }
        int minHeight = CockroachConfig.CLIMB_MIN_HEIGHT.get();
        int maxHeight = CockroachConfig.CLIMB_MAX_HEIGHT.get();
        boolean requireWalkAdvantage = CockroachConfig.ALT_WANDER_REQUIRE_WALK_ADVANTAGE.get();
        BlockPos origin = roach.blockPosition();

        int[] groundProbesUsed = {0};
        int[] occupancyQueriesUsed = {0};
        for (BlockPos base : nearestBaseCells(origin, CockroachConfig.CLIMB_SEARCH_RADIUS.get())) {
            double baseFeetY = standableSurfaceY(level, roach, base);
            if (Double.isNaN(baseFeetY)) {
                continue;
            }
            // 2026-09-27 user light rule: the base cell itself is face-independent, so this is
            // checked once per base cell — before either per-face candidate search runs — rather
            // than duplicated in findFaceCandidate for all four directions.
            if (!CockroachAltLocomotion.isDarkEnoughToStart(level, base)) {
                continue;
            }
            ClimbPlan plan = findFaceCandidate(serverLevel, roach, base, baseFeetY, minHeight, maxHeight,
                    requireWalkAdvantage, ClimbKind.MANTLE, groundProbesUsed, occupancyQueriesUsed, origin);
            if (plan == null) {
                plan = findFaceCandidate(serverLevel, roach, base, baseFeetY, minHeight, maxHeight,
                        requireWalkAdvantage, ClimbKind.PERCH, groundProbesUsed, occupancyQueriesUsed, origin);
            }
            if (plan != null) {
                return plan;
            }
        }
        return null;
    }

    /** One base cell's four horizontal faces, looking only for {@code wantedKind} — see
     *  {@link #find}'s "mantle wins over perch within a base cell" ordering. */
    @Nullable
    private static ClimbPlan findFaceCandidate(
            ServerLevel level, EntityCockroach roach, BlockPos base, double baseFeetY, int minHeight,
            int maxHeight, boolean requireWalkAdvantage, ClimbKind wantedKind, int[] groundProbesUsed,
            int[] occupancyQueriesUsed, BlockPos origin) {
        for (Direction face : Direction.Plane.HORIZONTAL) {
            BlockPos wall = base.relative(face);
            int height = climbableHeight(level, roach, base, wall, face, maxHeight, baseFeetY);

            BlockPos top = null;
            double perchFeetY = 0.0D;
            double perchMinFeetY = 0.0D;
            double perchMaxFeetY = 0.0D;

            if (wantedKind == ClimbKind.MANTLE) {
                if (height < minHeight || height > maxHeight) {
                    continue;
                }
                top = wall.above(height);
                if (!isEmptyNonFluid(level, top) || !isEmptyCollision(level, top.above())) {
                    continue;
                }
                BlockPos mantleLedge = wall.above(height - 1);
                if (!level.getBlockState(mantleLedge).isFaceSturdy(level, mantleLedge, Direction.UP)) {
                    continue;
                }
                if (CockroachAltLocomotion.isSunExposed(level, top)) {
                    continue;
                }
                if (!CockroachAltLocomotion.isDarkEnoughToStart(level, top)) {
                    continue;
                }
            } else {
                // Sol #2: run > climbMaxHeight (climbableHeight's own "at least maxHeight+1" sentinel)
                // is still a valid perch — it just clamps maxFeet to climbMaxHeight below, exactly like
                // a wall whose scan happened to stop right there.
                double maxFeet = Math.min(maxHeight, height - PERCH_TOP_CLEARANCE);
                if (maxFeet < PERCH_MIN_FEET_HEIGHT) {
                    continue;
                }
                double p = PERCH_MIN_FEET_HEIGHT + roach.getRandom().nextDouble() * (maxFeet - PERCH_MIN_FEET_HEIGHT);
                BlockPos perchAirCell = base.above((int) Math.floor(p));
                if (CockroachAltLocomotion.isSunExposed(level, perchAirCell)) {
                    continue;
                }
                if (!CockroachAltLocomotion.isDarkEnoughToStart(level, perchAirCell)) {
                    continue;
                }
                // F2: the cheap reservation-table lookup runs, and can reject the column, before any
                // occupancy-query budget is spent — only the real getEntitiesOfClass scan below counts
                // against MAX_OCCUPANCY_QUERIES.
                if (isColumnReserved(level, base, face)) {
                    continue;
                }
                if (occupancyQueriesUsed[0] >= MAX_OCCUPANCY_QUERIES) {
                    continue;
                }
                occupancyQueriesUsed[0]++;
                if (isColumnOccupiedByEntity(level, roach, base, height)) {
                    continue;
                }
                perchFeetY = baseFeetY + p;
                perchMinFeetY = baseFeetY + PERCH_MIN_FEET_HEIGHT;
                perchMaxFeetY = baseFeetY + maxFeet;
            }

            Path approachPath = null;
            boolean isOwnCell = base.equals(origin);
            if (!isOwnCell) {
                if (groundProbesUsed[0] >= MAX_GROUND_PROBES) {
                    continue;
                }
                groundProbesUsed[0]++;
                approachPath = roach.getNavigation().createPath(base, 0);
                if (approachPath == null || !approachPath.canReach()) {
                    continue;
                }
            }

            // No walk-advantage rule for perches (plan §1.3 item 2) — a perch has no destination
            // that walking could reach, so the cost model only ever applies to a mantle.
            if (wantedKind == ClimbKind.MANTLE && requireWalkAdvantage) {
                double climbRoute = horizontalDistance(roach, base) + height + CLIMB_ROUTE_MANTLE_STEP;
                if (CockroachAltLocomotion.walkIsAtLeastAsFast(roach, top, climbRoute)) {
                    continue;
                }
            }

            return new ClimbPlan(base, face, height, top, approachPath, wantedKind, baseFeetY,
                    perchFeetY, perchMinFeetY, perchMaxFeetY);
        }
        return null;
    }

    /**
     * Re-checks a {@link ClimbPlan}'s geometry, sun exposure, light (base cell and mantle-top/perch
     * position — 2026-09-27 user light rule) and (for a perch) occupancy, plus that
     * {@code attachBoundingBox} is collision-free right now — called by
     * {@code CockroachWallClimbGoal} immediately before committing {@code APPROACH} to
     * {@code ATTACH} (Sol #4/#5). {@code APPROACH} can run up to its own 100-tick timeout, long
     * enough for the wall to have changed, the perch band to have shrunk, or another roach to have
     * crowded into the exact attach spot since {@link #find} first chose this plan.
     */
    static boolean revalidate(EntityCockroach roach, ClimbPlan plan, AABB attachBoundingBox) {
        Level level = roach.level();
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        BlockPos base = plan.base();
        Direction face = plan.face();
        double baseFeetY = standableSurfaceY(level, roach, base);
        if (Double.isNaN(baseFeetY)) {
            return false;
        }
        // 2026-09-27 user light rule: re-checked here too — APPROACH can run up to its own 100-tick
        // timeout, long enough for the base cell to have brightened since find() first chose it.
        if (!CockroachAltLocomotion.isDarkEnoughToStart(level, base)) {
            return false;
        }
        BlockPos wall = base.relative(face);
        int maxHeight = CockroachConfig.CLIMB_MAX_HEIGHT.get();
        int height = climbableHeight(level, roach, base, wall, face, maxHeight, baseFeetY);

        if (plan.kind() == ClimbKind.MANTLE) {
            int minHeight = CockroachConfig.CLIMB_MIN_HEIGHT.get();
            if (height < minHeight || height > maxHeight) {
                return false;
            }
            BlockPos top = wall.above(height);
            if (!isEmptyNonFluid(level, top) || !isEmptyCollision(level, top.above())) {
                return false;
            }
            BlockPos mantleLedge = wall.above(height - 1);
            if (!level.getBlockState(mantleLedge).isFaceSturdy(level, mantleLedge, Direction.UP)) {
                return false;
            }
            if (CockroachAltLocomotion.isSunExposed(level, top)) {
                return false;
            }
            if (!CockroachAltLocomotion.isDarkEnoughToStart(level, top)) {
                return false;
            }
        } else {
            double maxFeet = Math.min(maxHeight, height - PERCH_TOP_CLEARANCE);
            double planFeet = plan.perchFeetY() - baseFeetY;
            if (maxFeet < PERCH_MIN_FEET_HEIGHT || planFeet > maxFeet + PERCH_REVALIDATE_TOLERANCE) {
                return false;
            }
            BlockPos perchAirCell = base.above((int) Math.floor(planFeet));
            if (CockroachAltLocomotion.isSunExposed(level, perchAirCell)) {
                return false;
            }
            if (!CockroachAltLocomotion.isDarkEnoughToStart(level, perchAirCell)) {
                return false;
            }
            // F1: skip the reservation-table lookup here — this roach is revalidating a plan it
            // already holds the (base, face) reservation for (CockroachWallClimbGoal#start() reserves
            // it before APPROACH ticks begin), so that reservation must never be what reads this
            // column as occupied to the very roach that owns it. isColumnOccupiedByEntity already
            // excludes `roach` itself, so only another roach actually in CLIMB here fails this.
            if (isColumnOccupiedByEntity(serverLevel, roach, base, height)) {
                return false;
            }
        }
        return level.noCollision(roach, attachBoundingBox);
    }

    /**
     * Plan §1.3's ASCEND/PERCH/DESCEND exit condition "{@code !stillAttached}" — whether the wall
     * block just past the roach's own half-width, in {@code face}, still presents a sturdy face
     * toward the roach. Probed slightly above the feet ({@value #ATTACH_PROBE_Y_OFFSET}) so a
     * doorway/overhang lip at foot height can't falsely read as "detached".
     */
    static boolean stillAttached(EntityCockroach roach, Direction face) {
        Level level = roach.level();
        double halfWidth = roach.getBbWidth() / 2.0D;
        double reach = halfWidth + ATTACH_PROBE_MARGIN;
        double x = roach.getX() + face.getStepX() * reach;
        double y = roach.getY() + ATTACH_PROBE_Y_OFFSET;
        double z = roach.getZ() + face.getStepZ() * reach;
        BlockPos probe = BlockPos.containing(x, y, z);
        return level.getBlockState(probe).isFaceSturdy(level, probe, face.getOpposite());
    }

    /**
     * How long a column reservation is honoured for before it is treated as stale and reusable
     * (2026-09-27 fix pass F2). {@code CockroachWallClimbGoal#stop()} — the only caller of
     * {@link #releaseColumn} — is never reached for a roach that is {@code discard()}ed, killed,
     * or otherwise removed mid-climb: vanilla's {@code LivingEntity#aiStep()} stops calling
     * {@code Mob#serverAiStep()} (hence {@code GoalSelector#tick()}, hence any running goal's
     * {@code stop()}) the instant the entity is dead or removed, so nothing ever frees that entry.
     * Without an expiry, {@link #RESERVED_COLUMNS} would only ever grow for the rest of the server
     * session. The budget covers the full APPROACH-through-DESCEND lifetime with room to spare: one
     * APPROACH timeout, plus ASCEND and DESCEND each budgeted a full {@code climbMaxTicks}, plus one
     * PERCH hold at its longest — a healthy climb calls {@link #releaseColumn} long before this.
     */
    private static long reservationLifetimeTicks() {
        return APPROACH_TIMEOUT_TICKS_FOR_EXPIRY
                + 2L * CockroachConfig.CLIMB_MAX_TICKS.get()
                + CockroachConfig.CLIMB_PERCH_MAX_TICKS.get();
    }

    /**
     * Reserves {@code (base, face)} on {@code level} for one active climb — Sol #4. Returns
     * {@code true} if the column was free (or its previous reservation had expired, F2) and is now
     * reserved; a caller that gets {@code false} should not have reached this point, since
     * {@link #find}/{@link #revalidate} already treat a reserved, unexpired column as occupied, but
     * the return value lets a caller assert that.
     */
    static boolean reserveColumn(ServerLevel level, BlockPos base, Direction face) {
        Map<ColumnKey, Long> reserved = RESERVED_COLUMNS.computeIfAbsent(level, unused -> new HashMap<>());
        ColumnKey key = new ColumnKey(base, face);
        long now = level.getGameTime();
        Long expiresAt = reserved.get(key);
        if (expiresAt != null && expiresAt > now) {
            return false;
        }
        reserved.put(key, now + reservationLifetimeTicks());
        return true;
    }

    /** Releases a column reserved by {@link #reserveColumn} — called from
     *  {@code CockroachWallClimbGoal#stop()}, always, so an aborted or preempted climb frees its
     *  column immediately rather than starving every other roach out of it. */
    static void releaseColumn(ServerLevel level, BlockPos base, Direction face) {
        Map<ColumnKey, Long> reserved = RESERVED_COLUMNS.get(level);
        if (reserved != null) {
            reserved.remove(new ColumnKey(base, face));
        }
    }

    /**
     * Sol #4's "the live-CLIMB-entity occupancy check alone only catches this after ATTACH" fix,
     * cheap half only: whether {@code (base, face)} is currently held by an unexpired
     * {@link #reserveColumn} entry — a column already reserved by another in-progress climb
     * (APPROACH included) reads as occupied too, not just one with a roach already physically in
     * {@code CLIMB} on it. No entity query, so {@link #findFaceCandidate} can run this (F2) before
     * charging {@link #MAX_OCCUPANCY_QUERIES}. Deliberately NOT consulted by {@link #revalidate}
     * (F1) — the plan being revalidated is what holds this exact reservation, so checking it here
     * would always read the roach's own column as occupied to itself.
     */
    private static boolean isColumnReserved(ServerLevel level, BlockPos base, Direction face) {
        Map<ColumnKey, Long> reserved = RESERVED_COLUMNS.get(level);
        if (reserved == null) {
            return false;
        }
        Long expiresAt = reserved.get(new ColumnKey(base, face));
        return expiresAt != null && expiresAt > level.getGameTime();
    }

    /** The expensive half: a live {@code EntityCockroach}-in-{@code CLIMB} AABB scan of the column,
     *  excluding {@code roach} itself. Callers charge this against {@link #MAX_OCCUPANCY_QUERIES}
     *  themselves where that budget applies (only {@link #findFaceCandidate}; {@link #revalidate}
     *  isn't budgeted). */
    private static boolean isColumnOccupiedByEntity(ServerLevel level, EntityCockroach roach, BlockPos base,
                                                      int run) {
        AABB column = new AABB(base).expandTowards(0.0D, run, 0.0D);
        return !level.getEntitiesOfClass(EntityCockroach.class, column, other ->
                other != roach && ((CockroachMovementState) other).buildingbridges$getMoveMode() == CockroachMoveMode.CLIMB
        ).isEmpty();
    }

    /**
     * Sol #3: the standable-ground test and its surface Y, computed together so {@link #find} and
     * {@link #revalidate} use exactly the same rule. Unlike the old "empty cell plus a sturdy FULL
     * block underneath" test, this accepts a carpet, slab or any other non-full collision shape
     * below {@code base} — the roach's true feet Y is wherever that shape's own top surface sits,
     * not {@code base.getY()}. Returns {@link Double#NaN} when {@code base} isn't standable at all
     * (its own cell isn't empty and dry, the cell below has fluid, or the cell below has no
     * collision to stand on).
     *
     * <p>2026-09-27 fix pass F3: when {@code base}'s OWN cell has a non-empty but low-profile
     * collision shape (a carpet, snow layer or bottom slab — {@code max(Y) <=
     * STANDABLE_LOW_PROFILE_MAX_Y}), that cell is standable in place, at a feet Y on top of that
     * shape. The old rule rejected it outright and fell back to the cell above, whose feetY didn't
     * match where {@code WalkNodeEvaluator.getStart()} actually places the roach's path-start node
     * (the carpeted cell itself, since the roach's own {@code getY()} still floors into it) —
     * {@code createPath}'s accuracy-0 target was then never reached, starving every candidate in a
     * carpeted room.
     */
    private static double standableSurfaceY(Level level, EntityCockroach roach, BlockPos base) {
        BlockState baseState = level.getBlockState(base);
        if (!baseState.getFluidState().isEmpty()) {
            return Double.NaN;
        }
        VoxelShape baseShape = baseState.getCollisionShape(level, base);
        if (!baseShape.isEmpty()) {
            double maxY = baseShape.max(Direction.Axis.Y);
            if (maxY > STANDABLE_LOW_PROFILE_MAX_Y) {
                return Double.NaN;
            }
            double feetY = base.getY() + maxY;
            return isClearAboveFeet(level, base, feetY, roach.getBbHeight()) ? feetY : Double.NaN;
        }
        // Otherwise keep the current "empty cell, surface below" rule, unchanged.
        BlockPos below = base.below();
        BlockState belowState = level.getBlockState(below);
        if (!belowState.getFluidState().isEmpty()) {
            return Double.NaN;
        }
        VoxelShape belowShape = belowState.getCollisionShape(level, below);
        if (belowShape.isEmpty()) {
            return Double.NaN;
        }
        return below.getY() + belowShape.max(Direction.Axis.Y);
    }

    /**
     * Shared clearance test for {@link #standableSurfaceY}'s low-profile-floor branch and
     * {@link #climbableHeight}'s {@code h == 0} case (2026-09-27 fix pass F3): whether the roach's
     * body, from {@code feetY} up to {@code feetY + bbHeight}, is free of collision. {@code cell}'s
     * own collision shape (a carpet, snow layer or bottom slab, if any) is already known by
     * construction to end at or below {@code feetY}, so the only extra check needed is whether the
     * body pokes up into {@code cell.above()}.
     */
    private static boolean isClearAboveFeet(Level level, BlockPos cell, double feetY, double bbHeight) {
        double topNeeded = feetY + bbHeight;
        return topNeeded <= cell.getY() + 1.0D || isEmptyCollision(level, cell.above());
    }

    /**
     * Plan §4.4: the number of consecutive {@code h ≥ 0} where the wall column
     * ({@code wall.above(h)}) presents a sturdy face toward {@code base} AND the climbing air
     * column ({@code base.above(h)}) has empty collision — capped at {@code maxHeight} (scanning
     * further can never yield an accepted height, so it isn't worth the extra block reads). Returns
     * a value strictly greater than {@code maxHeight} (the loop bound plus one) when every h up to
     * the cap kept succeeding, which mantle's caller-side {@code height > maxHeight} check rejects
     * exactly like a genuinely taller wall would, and which a perch candidate (Sol #2) still uses —
     * a wall that "continues past the scan" is at least {@code maxHeight} tall, so
     * {@code maxFeet = min(maxHeight, run - PERCH_TOP_CLEARANCE)} is still correct.
     *
     * <p>2026-09-27 fix pass F3: at {@code h == 0}, the roach's own air column is checked against
     * {@code feetY}/{@code bbHeight} via {@link #isClearAboveFeet} rather than a flat
     * {@code isEmptyCollision(base)} — a low-profile floor block (carpet, snow layer, bottom slab)
     * occupying {@code base}'s own lower sliver must not end the run at 0 when the roach's body
     * (which {@code feetY}, from {@link #standableSurfaceY}, already sits on top of that block's
     * own shape) still fits above it. {@code h >= 1} is unchanged.
     */
    private static int climbableHeight(Level level, EntityCockroach roach, BlockPos base, BlockPos wall,
                                         Direction face, int maxHeight, double feetY) {
        for (int h = 0; h <= maxHeight; h++) {
            BlockPos wallCell = wall.above(h);
            if (!level.getBlockState(wallCell).isFaceSturdy(level, wallCell, face.getOpposite())) {
                return h;
            }
            boolean columnClear = h == 0
                    ? isClearAboveFeet(level, base, feetY, roach.getBbHeight())
                    : isEmptyCollision(level, base.above(h));
            if (!columnClear) {
                return h;
            }
        }
        return maxHeight + 1;
    }

    private static boolean isEmptyCollision(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static boolean isEmptyNonFluid(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** Plan §4.4 "Cost": {@code dist_h(roach, b)} — plain horizontal distance to the base cell's
     *  centre. */
    private static double horizontalDistance(EntityCockroach roach, BlockPos base) {
        double dx = roach.getX() - (base.getX() + 0.5D);
        double dz = roach.getZ() - (base.getZ() + 0.5D);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Plan §4.4 "Scan base cells b with |dx|,|dz| ≤ climbSearchRadius and dy ∈ [-1, 1], nearest
     * first (ring order)". Sol #1: previously sliced down to a flat 64-cell cap before any
     * wall/standable check ran at all — with the default {@code climbSearchRadius} of 6 (13×13×3 =
     * 507 raw cells), that cap kept only the nearest 2-3 blocks in every direction and starved every
     * candidate in an ordinary room, which was a compounding cause of "0 of 100 roaches climb". The
     * two genuinely expensive operations per candidate — a real ground-path probe, a live-entity
     * occupancy query — already have their own per-{@link #find} budgets
     * ({@link #MAX_GROUND_PROBES}, {@link #MAX_OCCUPANCY_QUERIES}); every cell this returns only
     * ever costs a handful of cheap, chunk-cached block-state reads before one of those budgets is
     * reached, so no separate cap on the cell list itself is needed.
     */
    private static List<BlockPos> nearestBaseCells(BlockPos origin, int radius) {
        List<BlockPos> cells = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy : BASE_DY_OFFSETS) {
                    cells.add(origin.offset(dx, dy, dz));
                }
            }
        }
        cells.sort(Comparator.comparingDouble(pos -> ringDistance(origin, pos)));
        return cells;
    }

    /** Ring-order distance: horizontal distance dominates (matches the plan's "nearest first" on a
     *  cell the roach must walk to), {@code dy} only breaks ties among equally-far columns. */
    private static double ringDistance(BlockPos origin, BlockPos pos) {
        double dx = pos.getX() - origin.getX();
        double dz = pos.getZ() - origin.getZ();
        double dy = pos.getY() - origin.getY();
        return dx * dx + dz * dz + dy * dy * 0.01D;
    }
}
