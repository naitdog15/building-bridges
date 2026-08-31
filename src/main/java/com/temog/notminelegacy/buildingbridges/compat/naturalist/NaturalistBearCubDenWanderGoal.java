package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Keeps wild cubs within {@link #WANDER_RADIUS} blocks of their den.
 *
 * <p>Checks every {@link #SCAN_INTERVAL} ticks; when the cub has strayed beyond the radius it
 * navigates to a random point inside it (via {@link DefaultRandomPos#getPosTowards}).  The goal
 * stays active until the cub is within half the radius, providing a soft hysteresis so it does
 * not re-trigger immediately after arriving.
 *
 * <p>Tamed cubs have no den (cleared on tame) and are silently skipped.  Cubs without a den
 * (wild orphans) are also unaffected.
 */
public class NaturalistBearCubDenWanderGoal extends Goal {

    // WANDER_RADIUS and RETURN_DIST_SQ read from config at use-sites.
    private static final int    SCAN_INTERVAL   = 80;  // ~4 s between checks
    private static final double TRAVEL_SPEED    = 1.15;

    private final PathfinderMob cub;
    private final IBearTameCompanion tame;
    private int scanCooldown;

    public NaturalistBearCubDenWanderGoal(PathfinderMob cub) {
        this.cub = cub;
        this.tame = (IBearTameCompanion) cub;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--scanCooldown > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (!cub.isBaby()) return false;
        if (tame.buildingbridges$isTame()) return false;
        if (!tame.buildingbridges$hasDen()) return false;
        if (cub.getTarget() != null) return false;
        double wr = BearConfig.CUB_DEN_WANDER_RADIUS.get();
        return distSqrToDen() > wr * wr;
    }

    @Override
    public boolean canContinueToUse() {
        if (!tame.buildingbridges$hasDen() || cub.getNavigation().isDone()) return false;
        double half = BearConfig.CUB_DEN_WANDER_RADIUS.get() * 0.5;
        return distSqrToDen() > half * half;
    }

    /** Squared distance from the cub to its den centre, without allocating a Vec3 each tick. */
    private double distSqrToDen() {
        BlockPos den = tame.buildingbridges$getDenPos();
        return cub.distanceToSqr(den.getX() + 0.5, den.getY() + 0.5, den.getZ() + 0.5);
    }

    @Override
    public void start() {
        BlockPos den = tame.buildingbridges$getDenPos();
        // Aim for a random spot inside the radius rather than dead-centre so multiple cubs
        // spread out naturally rather than stacking on the den entrance.
        Vec3 target = DefaultRandomPos.getPosTowards(cub, 12, 4, Vec3.atCenterOf(den), Math.PI / 2);
        if (target != null) {
            cub.getNavigation().moveTo(target.x, target.y, target.z, TRAVEL_SPEED);
        } else {
            cub.getNavigation().moveTo(den.getX() + 0.5, den.getY(), den.getZ() + 0.5, TRAVEL_SPEED);
        }
    }

    @Override
    public void stop() {
        cub.getNavigation().stop();
    }
}
