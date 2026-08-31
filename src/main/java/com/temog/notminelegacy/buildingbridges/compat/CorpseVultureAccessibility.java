package com.temog.notminelegacy.buildingbridges.compat;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.whatremains.WhatRemainsConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import com.temog.notminelegacy.whatremains.entity.DecayStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import org.slf4j.Logger;

/**
 * Shared "can a vulture treat this corpse as prey" gate for the vulture-corpse-AI feature — used
 * by both {@code naturalist:vulture} and {@code alexsmobs:soul_vulture}, which is why this class
 * lives in the shared {@code buildingbridges.compat} package rather than under
 * {@code compat.alexsmobs} the way {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CorpseFlyAccessibility}
 * does — that one is AM-fly-specific, this one is deliberately species-neutral.
 *
 * <p><b>Two predicates, not one — this is the load-bearing design decision, see plan §3d.</b>
 * {@link #isCircleable} and {@link #isFeedable} answer genuinely different questions and must stay
 * separate:
 * <ul>
 *   <li>{@link #isCircleable} answers "is this a body a vulture would orbit," which has to be true
 *   the instant a player dies — a corpse in {@code FRESH} is exactly that image (a vulture already
 *   circling a critically wounded player simply keeps circling once the body hits the ground).
 *   {@code FRESH} lasts on the order of several real minutes at the default lifespan. A single gate
 *   that rejected {@code FRESH} would mean the vulture watches its target die and then, on the very
 *   next tick, decides the corpse isn't interesting and gives up — precisely the dead-quiet gap this
 *   two-predicate split exists to close. There are also deliberately NO placement checks here: a
 *   vulture can and should keep lazily circling above a corpse it cannot currently reach (sealed in,
 *   submerged, whatever) — the circling behaviour reads fine from the air regardless of whether a
 *   landing/feed attempt would presently succeed.</li>
 *   <li>{@link #isFeedable} answers "should a vulture actually descend and eat right now," which is
 *   the stricter, later-stage question — so it excludes {@code FRESH} (nothing to peck at yet on a
 *   still-fresh body) and adds the physical placement checks that make an actual landing attempt
 *   sensible (not fully submerged, not sealed in).</li>
 * </ul>
 *
 * <p><b>Deliberately absent: every environmental-repulsion check.</b> Unlike
 * {@code CorpseFlyAccessibility#isAccessible}, this class never reads {@code charLevel},
 * {@code frostLevel}, {@code scorchLevel}/{@code nether_ash}, or {@code waterloggedLevel}/
 * {@code ocean_bloat}. That is an explicit spec decision (plan §1 row S8), not an oversight: a
 * corpse cured by {@code nether_ash} scorching is exactly the kind of carrion a Soul Vulture — a
 * Nether-native scavenger — is supposed to find appetizing, not repulsive. Flies get to find a
 * charred/frozen/ash-cured/bloated corpse off-putting because they're an ordinary-world nuisance
 * insect; vultures are purpose-built carrion eaters and the whole point of adding Soul Vultures to
 * this feature is that they operate exactly where flies wouldn't. Do not add any of the fly's
 * repulsion checks here even by analogy — re-adding them would silently break Soul Vulture feeding
 * on every Nether corpse, since Nether corpses are scorched by definition.
 *
 * <p>This class must never call {@code CorpseFlyAccessibility.isAccessible}, and must never cause
 * that class's private submerged/sealed-in helpers to be widened to package- or public-visibility
 * — the two small checks this class needs ({@link #isFullySubmergedInLiquid} and
 * {@link #hasOpenFaceNearby}) are re-implemented locally below, copied (logic and reasoning) from
 * the fly's private helpers of the same name. There is also no sky-path/flood-fill check here —
 * that is spawn-only logic that exists solely to stop the fly system from conjuring a brand-new fly
 * inside a sealed vault; vultures are never spawned by this feature (plan §1 row S2 — only vultures
 * already alive in the world participate), so there is nothing analogous to gate.
 */
public final class CorpseVultureAccessibility {

    private static final Logger LOGGER = LogUtils.getLogger();

    private CorpseVultureAccessibility() {}

    /**
     * Permissive gate for orbiting/circling. True for {@code FRESH}, {@code EARLY_DECAY},
     * {@code MID_DECAY}, {@code LATE_DECAY} and {@code ADVANCED_DECAY}. False only for
     * {@code SKELETAL} (a bare exoskeleton with nothing left to feed on — see
     * {@code CorpseFleshBaker#resolve}'s SKELETAL guard) and {@code COLLAPSE} (the corpse is about
     * to disappear entirely). Deliberately includes {@code FRESH} — see class javadoc — and
     * performs no placement/environment checks at all: a vulture may keep circling a corpse it
     * cannot currently reach.
     */
    public static boolean isCircleable(CorpseEntity corpse) {
        DecayStage stage = corpse.getDecayStage();
        if (stage == DecayStage.SKELETAL || stage == DecayStage.COLLAPSE) {
            LOGGER.debug("[WhatRemains/Vulture] corpse {} not circleable: stage {} has nothing left worth orbiting",
                    corpse.getId(), stage);
            return false;
        }
        return true;
    }

    /**
     * Stricter gate for an actual descend-and-feed attempt. Requires ALL of:
     * <ol>
     *   <li>stage is {@code EARLY_DECAY}, {@code MID_DECAY}, {@code LATE_DECAY} or
     *   {@code ADVANCED_DECAY} — NOT {@code FRESH} (nothing to peck at on a still-fresh body yet),
     *   NOT {@code SKELETAL}, NOT {@code COLLAPSE};</li>
     *   <li>not fully submerged in a liquid ({@link #isFullySubmergedInLiquid});</li>
     *   <li>not sealed in — at least one of the 6 orthogonal neighbors is not a full collision
     *   block ({@link #hasOpenFaceNearby}).</li>
     * </ol>
     * No environmental-repulsion checks of any kind — see class javadoc.
     */
    public static boolean isFeedable(CorpseEntity corpse) {
        DecayStage stage = corpse.getDecayStage();
        // TESTING ONLY (WhatRemainsConfig.debugVulturesIgnoreDecayStage) — treat a FRESH corpse as
        // already feedable so landing/feeding can be exercised without waiting out the first few
        // real minutes of decay. Mirrors the fly system's debugFliesIgnoreDecayStage flag. SKELETAL
        // and COLLAPSE are deliberately still rejected below even with this on: there is genuinely
        // no flesh left to feed on, so allowing it would test a state that can never occur in play.
        if (stage == DecayStage.FRESH && WhatRemainsConfig.debugVulturesIgnoreDecayStage) {
            return !isFullySubmergedInLiquid(corpse) && hasOpenFaceNearby(corpse);
        }
        if (stage == DecayStage.FRESH) {
            LOGGER.debug("[WhatRemains/Vulture] corpse {} not feedable: still FRESH, nothing to peck at yet",
                    corpse.getId());
            return false;
        }
        if (stage == DecayStage.SKELETAL || stage == DecayStage.COLLAPSE) {
            LOGGER.debug("[WhatRemains/Vulture] corpse {} not feedable: stage {} has no flesh left to feed on",
                    corpse.getId(), stage);
            return false;
        }

        if (isFullySubmergedInLiquid(corpse)) {
            LOGGER.debug("[WhatRemains/Vulture] corpse {} not feedable: fully submerged in a liquid", corpse.getId());
            return false;
        }

        if (!hasOpenFaceNearby(corpse)) {
            LOGGER.debug("[WhatRemains/Vulture] corpse {} not feedable: sealed in (no open face on any of the 6 neighbors)",
                    corpse.getId());
            return false;
        }

        return true;
    }

    /**
     * Eye genuinely in the fluid tag AND the bounding box actually touching it — copied from
     * {@code CorpseFlyAccessibility#isFullySubmergedInLiquid}, whose javadoc explains why this
     * mirrors vanilla's own {@code Entity#isUnderWater()} shape (eye-in-fluid AND in-fluid, not the
     * broader "touched anywhere" {@code isInWater()}/{@code isInLava()} alone) generalized to both
     * water and lava. A partially wet/scorched corpse — liquid just lapping at part of it, not
     * covering the eye — still counts as feedable.
     */
    private static boolean isFullySubmergedInLiquid(CorpseEntity corpse) {
        return (corpse.isEyeInFluid(FluidTags.WATER) && corpse.isInWater())
                || (corpse.isEyeInFluid(FluidTags.LAVA) && corpse.isInLava());
    }

    /**
     * True as soon as one orthogonal neighbor isn't a full solid block — copied from
     * {@code CorpseFlyAccessibility#hasOpenFaceNearby}. A corpse lying in the open always has at
     * least one open face (typically straight up); one entombed in solid blocks on every side has
     * none.
     */
    private static boolean hasOpenFaceNearby(CorpseEntity corpse) {
        BlockPos pos = corpse.blockPosition();
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            if (!corpse.level().getBlockState(neighbor).isCollisionShapeFullBlock(corpse.level(), neighbor)) {
                return true;
            }
        }
        return false;
    }
}
