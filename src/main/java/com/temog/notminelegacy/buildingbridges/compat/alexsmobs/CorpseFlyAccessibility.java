package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import com.temog.notminelegacy.whatremains.entity.DecayStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.HashSet;

/**
 * Shared "can a fly actually get to this corpse" gate — round 14 of the corpse-fly system (see
 * {@link AMFlyCorpseAttractionGoal} for the approach/land half and
 * {@code WhatRemainsFlyCorpseEvents} for the spawn half, both of which call
 * {@link #isAccessible(CorpseEntity)} rather than duplicating this logic).
 *
 * <p>Four disqualifying conditions, all cheap (no navigation/pathfinding involved — this is a
 * coarse "is it even worth trying" filter, not a real reachability solve):
 * <ul>
 *   <li><b>Fully submerged in a liquid</b> — round 17: generalized from water-only to any liquid,
 *   after a corpse fully immersed in lava was still spawning flies onto it (which then died the
 *   instant they touched the lava). Mirrors vanilla's own {@code Entity#isUnderWater()} shape
 *   ({@code wasEyeInWater && isInWater()} — eye genuinely in the fluid AND the bounding box
 *   actually touching it) but generalized to lava too via {@link #isFullySubmergedInLiquid}, since
 *   vanilla has no built-in "isUnderLava()" counterpart. A partially wet/scorched corpse (liquid
 *   just lapping at part of it, not covering the eye) still counts as accessible — same nuance the
 *   original water-only check already had, now preserved for both fluids.</li>
 *   <li><b>Sealed in</b> — none of the 6 blocks orthogonally adjacent to the corpse's own block
 *   position are passable. A corpse lying in the open always has at least one open face (typically
 *   straight up); one that's been entombed in solid blocks on every side has none.</li>
 *   <li><b>Environmentally repulsive</b> — round 17: a corpse meaningfully charred, frozen,
 *   nether-ash-cured, or ocean-bloated no longer reads as appetizing carrion, regardless of whether
 *   it's still physically touching the lava/snow/water that produced that state. Unlike the two
 *   conditions above (momentary physical placement), this checks the corpse's own lingering
 *   environmental trackers directly — see {@link #isEnvironmentallyRepulsive}. Deliberately does
 *   NOT cover desert (sun-mummified) or cave (calcified): both are still slow, ordinary organic
 *   decay to a fly, just visually and rate-wise different, not something that should turn flies away
 *   outright.</li>
 *   <li><b>Truly SKELETAL (no flesh at all)</b> — playtest feedback: a corpse in the final bare-
 *   exoskeleton stage has nothing left for a fly to feed on, so it is never accessible regardless of
 *   environment/placement. This is deliberately a {@code DecayStage} check, not a "no flesh baked"
 *   check derived from {@code CorpseFleshBaker} — the fly system has no reason to depend on the
 *   client-only baker, and the decay stage IS the single source of truth for "has flesh" now that
 *   {@code ADVANCED_DECAY} (the OLD SKELETAL stage, same fraction/position, just renamed) still has
 *   real flesh remnants and keeps drawing flies exactly as before.</li>
 * </ul>
 *
 * <p><b>Round 16 — the sea-level depth condition was removed.</b> It used to reject any corpse
 * more than 20 blocks below {@code Level#getSeaLevel()} (vanilla 63, so a hard cutoff at y&lt;43)
 * on the theory that flies are a surface nuisance and shouldn't linger deep in a cave/mineshaft.
 * In practice this silently zeroed out attraction AND spawning for any corpse in a normal
 * underground base — confirmed via the user's own {@code run/logs/latest.log}, which shows their
 * real dev world (a normal, non-superflat overworld, so sea level is the vanilla default 63)
 * putting the player at y=-60, 123 blocks past the cutoff. That is a total, silent,
 * decay-stage-independent failure indistinguishable from "flies are just broken" — exactly what
 * was reported three times. The "don't chase a corpse entombed in solid rock" intent this
 * condition was going for is already fully covered by the sealed-in / open-face check above, which
 * doesn't care how deep underground that open face is — a normal room or corridor a player actually
 * lives in always has one, however far below y=0 it sits. Do not re-add a sea-level-relative depth
 * cutoff; if a depth limit is wanted again, anchor it to {@code Level#getMinBuildHeight()} instead
 * of sea level so it scales with the world's actual floor rather than penalizing ordinary
 * underground builds.
 *
 * <p><b>Round 17 also adds {@link #hasSkyPathAccess}, a separate, STRICTER, SPAWN-ONLY check</b>
 * (not used by attraction/landing — an already-flying fly that reached a corpse via the coarser
 * {@link #isAccessible} gate above is left alone). Spawning a brand-new fly out of thin air near a
 * corpse that has no real way out to open sky reads as flies materializing inside a sealed
 * vault/mine, which is worse than just not spawning one at all.</p>
 */
public final class CorpseFlyAccessibility {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Bounds {@link #hasSkyPathAccess}'s flood-fill so a corpse in a large open cave system can't
     *  trigger an unbounded search — the search simply gives up (treated as "no confirmed path")
     *  once this many cells have been visited, rather than exhaustively exploring. Generous enough
     *  to escape a normal room/corridor/stairwell up to the surface. */
    private static final int MAX_SKY_PATH_SEARCH_NODES = 512;

    private CorpseFlyAccessibility() {}

    /** How present an environmental tracker must be before it makes a corpse unappealing to flies —
     *  low enough to catch a genuinely noticeable case, not just a graze. */
    private static final float REPULSIVE_THRESHOLD = 0.3F;

    public static boolean isAccessible(CorpseEntity corpse) {
        if (corpse.getDecayStage() == DecayStage.SKELETAL) {
            LOGGER.debug("[WhatRemains/Fly] corpse {} inaccessible: SKELETAL stage has no flesh left to feed on",
                    corpse.getId());
            return false;
        }

        if (isFullySubmergedInLiquid(corpse)) {
            LOGGER.debug("[WhatRemains/Fly] corpse {} inaccessible: fully submerged in a liquid", corpse.getId());
            return false;
        }

        Level level = corpse.level();
        if (!hasOpenFaceNearby(level, corpse.blockPosition())) {
            LOGGER.debug("[WhatRemains/Fly] corpse {} inaccessible: sealed in (no open face on any of the 6 neighbors)",
                    corpse.getId());
            return false;
        }

        if (isEnvironmentallyRepulsive(corpse)) {
            LOGGER.debug("[WhatRemains/Fly] corpse {} inaccessible: environment (char/frost/nether-ash/ocean) makes it unappealing",
                    corpse.getId());
            return false;
        }

        return true;
    }

    /** See the round-17 javadoc note above. Checked against the corpse's own lingering trackers,
     *  not current physical placement — a charred corpse dragged out of the lava stays unappealing,
     *  matching {@code charLevel}'s own one-way "never decreases" semantics. */
    private static boolean isEnvironmentallyRepulsive(CorpseEntity corpse) {
        if (corpse.getCharLevel() >= REPULSIVE_THRESHOLD) return true;
        if (corpse.getFrostLevel() >= REPULSIVE_THRESHOLD) return true;
        if (corpse.getScorchLevel() >= REPULSIVE_THRESHOLD && "nether_ash".equals(corpse.getScorchStyle())) return true;
        if (corpse.getWaterloggedLevel() >= REPULSIVE_THRESHOLD && "ocean_bloat".equals(corpse.getWaterloggedStyle())) return true;
        return false;
    }

    /** See the round-17 javadoc note above — a stricter check used ONLY by the spawn path, never
     *  by attraction/landing. */
    public static boolean hasSkyPathAccess(CorpseEntity corpse) {
        Level level = corpse.level();
        BlockPos start = corpse.blockPosition();

        if (level.canSeeSky(start)) {
            return true;
        }

        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        HashSet<BlockPos> visited = new HashSet<>();
        frontier.add(start);
        visited.add(start);

        while (!frontier.isEmpty() && visited.size() < MAX_SKY_PATH_SEARCH_NODES) {
            BlockPos current = frontier.poll();
            for (Direction direction : Direction.values()) {
                BlockPos next = current.relative(direction);
                if (!visited.add(next)) continue;
                if (level.getBlockState(next).isCollisionShapeFullBlock(level, next)) continue;
                if (level.canSeeSky(next)) return true;
                frontier.add(next);
            }
        }

        LOGGER.debug("[WhatRemains/Fly] corpse {} has no confirmed sky path within {} cells — spawn skipped",
                corpse.getId(), MAX_SKY_PATH_SEARCH_NODES);
        return false;
    }

    /** Eye genuinely in the fluid tag AND the bounding box actually touching it — see class
     *  javadoc for why this mirrors {@code Entity#isUnderWater()}'s own shape instead of the
     *  broader (touched-anywhere) {@code isInWater()}/{@code isInLava()} alone, which would
     *  incorrectly disqualify a corpse with just a shallow puddle or a stray lava drip lapping at
     *  its edge. {@code isEyeInFluid} is Forge-deprecated in favour of {@code isEyeInFluidType},
     *  but it's the exact method vanilla's own non-deprecated {@code isUnderWater()} calls
     *  internally for water — using it directly (and the same way for lava) is the real mechanism,
     *  not a workaround. */
    private static boolean isFullySubmergedInLiquid(CorpseEntity corpse) {
        return (corpse.isEyeInFluid(FluidTags.WATER) && corpse.isInWater())
                || (corpse.isEyeInFluid(FluidTags.LAVA) && corpse.isInLava());
    }

    /** True as soon as one orthogonal neighbor isn't a full solid block — see class javadoc. */
    private static boolean hasOpenFaceNearby(Level level, BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!level.getBlockState(neighbor).isCollisionShapeFullBlock(level, neighbor)) {
                return true;
            }
        }
        return false;
    }
}
