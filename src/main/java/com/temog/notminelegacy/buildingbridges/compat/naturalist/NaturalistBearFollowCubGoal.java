package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Bear;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;

/**
 * Softly keeps adult bears drifting back toward nearby cubs when idle.
 *
 * This is the parent-side counterpart to {@link NaturalistBearCubFollowParentGoal}.
 * Cubs already walk toward adults; this goal ensures adults also close the gap
 * when they wander too far, so family groups stay loosely together.
 *
 * Deliberately soft:
 *   - Priority 7 (lowest movement priority) — every eating, foraging, raiding,
 *     and bee-flee goal preempts it. The bear only ambles toward the cub when
 *     there is genuinely nothing else to do.
 *   - Start/stop thresholds (24 blocks / 10 blocks) are wide enough that a wild
 *     adult can actually complete a normal wander (native {@code RandomStrollGoal},
 *     priority 8) before this goal's higher precedence reels it back in. The old
 *     8/5-block thresholds were tripped by nearly every single stroll, so adults
 *     with a nearby cub effectively never left the den's immediate vicinity — see
 *     "Bear den wander tether" in mob-collision-guide.md follow-up notes.
 *   - Speed 0.9 — a gentle amble, not an urgent chase.
 *   - No movement if the bear has an active target (combat always takes priority).
 *   - Ordered sit blocks the goal (commanded bears stay put).
 *
 * Entity scan is throttled to every 20 ticks. No parent-child relationship is
 * tracked — the goal follows the nearest living cub, mirroring the cub goal's
 * nearest-adult lookup.
 */
public class NaturalistBearFollowCubGoal extends Goal {

    // Scan box must stay comfortably wider than START_FOLLOW_SQ's distance, or a cub that has
    // genuinely wandered past the follow threshold falls outside the scan box first and is
    // never found — silently disabling the goal instead of triggering it.
    private static final double SCAN_H          = 40.0D;
    private static final double SCAN_V          = 12.0D;
    private static final double START_FOLLOW_SQ = 576.0D; // start when cub > 24 blocks away
    private static final double STOP_FOLLOW_SQ  = 100.0D; // settle when within 10 blocks
    private static final int    RECALC          = 20;      // re-path every 20 ticks while active

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private final double speed;
    private Bear cub;
    private int recalc;
    private int scanCooldown;

    public NaturalistBearFollowCubGoal(PathfinderMob bear, double speed) {
        this.bear  = bear;
        this.tame  = (IBearTameCompanion) bear;
        this.speed = speed;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isOrderedToSit()) return false;
        if (bear.getTarget() != null) return false;
        if (--scanCooldown <= 0) {
            scanCooldown = 20;
            this.cub = findNearestCub();
        }
        if (cub == null || !cub.isAlive()) return false;
        return bear.distanceToSqr(cub) > START_FOLLOW_SQ;
    }

    @Override
    public boolean canContinueToUse() {
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isOrderedToSit()) return false;
        if (bear.getTarget() != null) return false;
        if (cub == null || !cub.isAlive()) return false;
        return bear.distanceToSqr(cub) > STOP_FOLLOW_SQ;
    }

    @Override
    public void start() {
        recalc = 0;
    }

    @Override
    public void stop() {
        cub = null;
        bear.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (cub == null) return;
        bear.getLookControl().setLookAt(cub, 10.0F, (float) bear.getMaxHeadXRot());
        if (--recalc <= 0) {
            recalc = RECALC;
            bear.getNavigation().moveTo(cub, speed);
        }
    }

    private Bear findNearestCub() {
        List<Bear> nearby = bear.level().getEntitiesOfClass(Bear.class,
            bear.getBoundingBox().inflate(SCAN_H, SCAN_V, SCAN_H),
            b -> b.isBaby() && b.isAlive());
        Bear best    = null;
        double bestSq = Double.MAX_VALUE;
        for (Bear b : nearby) {
            double d = bear.distanceToSqr(b);
            if (d < bestSq) { bestSq = d; best = b; }
        }
        return best;
    }
}
