package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Landing-cell search + fly-path probing for {@link CockroachFlightWanderGoal} — plan §1 Feature 4
 * "Planner". Pure static helper; the only piece of actual navigation state is the caller's own
 * standalone {@link FlyingPathNavigation}, which is never installed on the mob (plan D8 — the
 * roach's real navigator/{@code MoveControl} are never swapped).
 *
 * <p><b>Probe budget</b> (plan: "at most 3 fly and 3 walk probes per roll"): of up to
 * {@value #SAMPLE_COUNT} sampled-and-settled candidates, only the top {@value #TOP_CANDIDATES} (by
 * brightness/height score) get a ground-path probe at all — one {@code createPath} call each, so at
 * most {@value #TOP_CANDIDATES} walk probes total. That same probe's result is reused for both the
 * "ground unreachable" score bonus AND the walk-advantage rejection below, so no second ground probe
 * is ever spent on a candidate already probed once. Those (re-ranked by the now-complete score) then
 * each get one {@code flyNav.createPath} call, stopping at the first survivor — at most
 * {@value #TOP_CANDIDATES} fly probes total.
 */
final class CockroachFlightPlanner {

    /** Candidate cells sampled per roll before any ranking (plan §1). */
    private static final int SAMPLE_COUNT = 16;
    /** How far straight down a sampled cell may settle onto a standable landing spot. */
    private static final int SETTLE_MAX_DROP = 6;
    /** A settled candidate this close (blocks, squared) to the roach's own cell is dropped — flying
     *  one block over is not a "flight" in any meaningful sense (plan: "within 2 blocks"). */
    private static final double MIN_CANDIDATE_DIST_SQR = 4.0D;
    /** Score bonus for a candidate that ends up net above the roach (encourages ledges/tables). */
    private static final double SCORE_BONUS_ABOVE = 2.0D;
    /** Score bonus for a candidate the GROUND navigator cannot reach at all — a genuine "only
     *  flight gets you there" spot. Only added for the top-scored candidates (plan's probe budget,
     *  see class doc). */
    private static final double SCORE_BONUS_GROUND_UNREACHABLE = 6.0D;
    /** How many brightness/height-ranked candidates receive the expensive ground + fly probes. */
    private static final int TOP_CANDIDATES = 3;

    private CockroachFlightPlanner() {}

    /** A survivor: where to land, and the standalone-nav {@link Path} already probed to reach it. */
    record FlightPlan(BlockPos landingCell, Path flyPath) {}

    /**
     * Samples, settles, scores and probes up to {@link #SAMPLE_COUNT} landing candidates around
     * {@code roach} and returns the first one that is actually flyable, or {@code null} if none
     * survive. {@code flyNav} is the caller's own standalone navigation (never installed on the
     * mob) — this method only ever calls {@link FlyingPathNavigation#createPath(BlockPos, int)} on
     * it, never {@code moveTo} or anything else that would start steering it. 2026-09-27 user light
     * rule: a settled candidate whose own light is not strictly below
     * {@link CockroachAltLocomotion#ALT_START_MAX_LIGHT_EXCLUSIVE} is dropped before it is even
     * scored — {@link CockroachAltLocomotion#canStartAltWander} separately covers the roach's own
     * position, so together every survivor of {@code find} has both pos and destination dark
     * enough to start.
     */
    @Nullable
    static FlightPlan find(EntityCockroach roach, FlyingPathNavigation flyNav) {
        Level level = roach.level();
        RandomSource random = roach.getRandom();
        BlockPos origin = roach.blockPosition();
        double minDist = CockroachConfig.FLIGHT_MIN_DISTANCE.get();
        double maxDist = CockroachConfig.FLIGHT_MAX_DISTANCE.get();

        List<Candidate> candidates = new ArrayList<>(SAMPLE_COUNT);
        for (int i = 0; i < SAMPLE_COUNT; i++) {
            double angle = random.nextDouble() * (Math.PI * 2.0D);
            double horizontalDist = minDist + random.nextDouble() * (maxDist - minDist);
            int dx = Mth.floor(Math.cos(angle) * horizontalDist);
            int dz = Mth.floor(Math.sin(angle) * horizontalDist);
            int dy = random.nextInt(9) - 3; // sample dy in [-3, +5], plan §1

            BlockPos settled = settle(level, origin.offset(dx, dy, dz));
            if (settled == null || settled.distSqr(origin) < MIN_CANDIDATE_DIST_SQR
                    || CockroachAltLocomotion.isSunExposed(level, settled)) {
                continue;
            }
            // 2026-09-27 user light rule: a landing cell this bright never survives as a candidate
            // at all — brightness is computed once here and reused for the score below, so this is
            // not a second getMaxLocalRawBrightness() call on top of the old scoring one.
            int brightness = level.getMaxLocalRawBrightness(settled);
            if (brightness >= CockroachAltLocomotion.ALT_START_MAX_LIGHT_EXCLUSIVE) {
                continue;
            }
            int netDy = settled.getY() - origin.getY();
            double score = -brightness * 2.0D + (netDy > 0 ? SCORE_BONUS_ABOVE : 0.0D);
            candidates.add(new Candidate(settled, score));
        }
        if (candidates.isEmpty()) {
            return null;
        }

        candidates.sort(Comparator.comparingDouble(Candidate::score).reversed());
        List<Candidate> top = candidates.subList(0, Math.min(TOP_CANDIDATES, candidates.size()));

        for (Candidate candidate : top) {
            Path groundPath = roach.getNavigation().createPath(candidate.cell, 0);
            candidate.groundPath = groundPath;
            if (groundPath == null || !groundPath.canReach()) {
                candidate.score += SCORE_BONUS_GROUND_UNREACHABLE;
            }
        }
        top.sort(Comparator.comparingDouble(Candidate::score).reversed());

        boolean requireWalkAdvantage = CockroachConfig.ALT_WANDER_REQUIRE_WALK_ADVANTAGE.get();
        double speedScale = CockroachConfig.ALT_LOCOMOTION_SPEED_SCALE.get();
        for (Candidate candidate : top) {
            Path flyPath = flyNav.createPath(candidate.cell, 0);
            if (flyPath == null || !flyPath.canReach()) {
                continue;
            }
            boolean groundReachesToo = candidate.groundPath != null && candidate.groundPath.canReach();
            if (requireWalkAdvantage && groundReachesToo
                    && candidate.groundPath.getNodeCount() <= flyPath.getNodeCount() / speedScale) {
                continue; // plan's cost model: walking there is at least as fast — no genuine shortcut
            }
            return new FlightPlan(candidate.cell, flyPath);
        }
        return null;
    }

    /**
     * Scans straight down from {@code raw} for the first cell with empty collision and no fluid
     * whose block below has a sturdy UP face and no fluid — a standable landing spot (plan §1:
     * "settle each down ≤6"). {@code null} if none is found within {@link #SETTLE_MAX_DROP} or an
     * unloaded chunk is hit along the way.
     */
    @Nullable
    private static BlockPos settle(Level level, BlockPos raw) {
        BlockPos.MutableBlockPos pos = raw.mutable();
        for (int i = 0; i <= SETTLE_MAX_DROP; i++) {
            BlockPos below = pos.below();
            if (!level.isLoaded(pos) || !level.isLoaded(below)) {
                return null;
            }
            BlockState state = level.getBlockState(pos);
            BlockState belowState = level.getBlockState(below);
            boolean emptyHere = state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
            boolean sturdyBelow = belowState.getFluidState().isEmpty()
                    && belowState.isFaceSturdy(level, below, Direction.UP);
            if (emptyHere && sturdyBelow) {
                return pos.immutable();
            }
            pos.move(Direction.DOWN);
        }
        return null;
    }

    /** Mutable only so the ground-reachability probe can add its score bonus and stash the probed
     *  {@link Path} for reuse by the walk-advantage check (class doc's probe budget) — never
     *  exposed outside this class. */
    private static final class Candidate {
        private final BlockPos cell;
        private double score;
        private Path groundPath;

        Candidate(BlockPos cell, double score) {
            this.cell = cell;
            this.score = score;
        }

        double score() {
            return score;
        }
    }
}
