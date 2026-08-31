package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Bear;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;
import java.util.List;

/**
 * Drop-in replacement for Naturalist's {@code DistancedFollowParentGoal}.
 *
 * The native goal claims NO movement flags (exactly like vanilla FollowParentGoal),
 * so it issues {@code getNavigation().moveTo(parent)} every recalc tick while running
 * concurrently with every other goal. For our food/honey/berry pickup goals this means
 * the cub's navigation is constantly stomped back toward the parent — the cub oscillates
 * and almost never reaches a dropped item, so it never picks up and never eats.
 *
 * This version claims {@code Flag.MOVE} so it participates in normal goal arbitration:
 * the pickup goals (strictly better priority) cleanly preempt it, the cub walks to the
 * item, eats, then resumes following its parent.
 */
public class NaturalistBearCubFollowParentGoal extends Goal {

    private static final double SCAN_H         = 16.0D;
    private static final double SCAN_V         = 8.0D;
    private static final double START_FOLLOW_SQ = 12.0D;  // begin pathing when > ~3.5 blocks from parent
    private static final double STOP_FOLLOW_SQ  = 6.25D;  // settle when within ~2.5 blocks
    private static final int    RECALC          = 10;

    private final PathfinderMob cub;
    private final double speed;
    private Bear parent;
    private int recalc;
    private int scanCooldown;

    public NaturalistBearCubFollowParentGoal(PathfinderMob cub, double speed) {
        this.cub = cub;
        this.speed = speed;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!cub.isBaby()) return false;
        // Throttle the entity scan to every 20 ticks. Between scans we reuse the
        // cached parent reference — the scan is a 32×16×32 box getEntitiesOfClass
        // that was previously running every tick, which dominates per-bear server cost.
        if (--scanCooldown <= 0) {
            scanCooldown = 20;
            this.parent = findParent(); // may set to null if no adult nearby
        }
        if (parent == null || !parent.isAlive()) return false;
        return cub.distanceToSqr(parent) > START_FOLLOW_SQ;
    }

    @Override
    public boolean canContinueToUse() {
        if (!cub.isBaby()) return false;
        if (parent == null || !parent.isAlive()) return false;
        return cub.distanceToSqr(parent) > STOP_FOLLOW_SQ;
    }

    @Override
    public void start() {
        recalc = 0;
    }

    @Override
    public void stop() {
        parent = null;
        cub.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (parent == null) return;
        cub.getLookControl().setLookAt(parent, 10.0F, (float) cub.getMaxHeadXRot());
        if (--recalc <= 0) {
            recalc = RECALC;
            cub.getNavigation().moveTo(parent, speed);
        }
    }

    private Bear findParent() {
        List<Bear> nearby = cub.level().getEntitiesOfClass(Bear.class,
            cub.getBoundingBox().inflate(SCAN_H, SCAN_V, SCAN_H),
            b -> !b.isBaby() && b != cub && b.isAlive());
        Bear best = null;
        double bestSq = Double.MAX_VALUE;
        for (Bear b : nearby) {
            double d = cub.distanceToSqr(b);
            if (d < bestSq) { bestSq = d; best = b; }
        }
        return best;
    }
}
