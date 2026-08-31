package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Makes a wild bear walk back toward its home den when it has no attack target
 * and has strayed more than {@link #ACTIVATE_DIST} blocks from its home anchor.
 *
 * <p>Added at goal priority 9 (lowest), so every eating/combat/foraging/flee goal
 * preempts it. The goal only fires for untamed bears; tamed bears follow their owner
 * instead and should never have this running.
 *
 * <p>Home position is supplied via {@link IBearTameCompanion#buildingbridges$getDenPos()},
 * set when the bear is assigned a den (den anchor) or in {@code finalizeSpawn} (spawn position).
 */
public class NaturalistBearReturnHomeGoal extends Goal {

    // ACTIVATE_DIST read from BearConfig.ABANDON_CHASE_DIST at use-sites (same concept).
    private static final double ARRIVE_DIST = 8.0;

    private final PathfinderMob mob;
    private final IBearTameCompanion bear;
    private final double speed;

    public NaturalistBearReturnHomeGoal(PathfinderMob mob, double speed) {
        this.mob   = mob;
        this.bear  = (IBearTameCompanion) mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (mob.getTarget() != null) return false;
        if (bear.buildingbridges$isTame() || !bear.buildingbridges$hasHome()) return false;

        com.starfish_studios.naturalist.common.entity.Bear natBear =
            (com.starfish_studios.naturalist.common.entity.Bear) mob;
        if (natBear.isEating() || natBear.isSitting() || natBear.isSleeping()) return false;

        BlockPos home = bear.buildingbridges$getHomePos();
        double act = BearConfig.ABANDON_CHASE_DIST.get();
        return distSqrTo(home) > act * act;
    }

    @Override
    public void start() {
        BlockPos home = bear.buildingbridges$getHomePos();
        if (home != null) {
            mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, speed);
        }
    }

    @Override
    public boolean canContinueToUse() {
        if (mob.getTarget() != null || mob.getNavigation().isDone()) return false;
        if (!bear.buildingbridges$hasHome()) return false;
        return distSqrTo(bear.buildingbridges$getHomePos()) > ARRIVE_DIST * ARRIVE_DIST;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    /** Squared distance from the bear to a block centre, without allocating a Vec3 each call. */
    private double distSqrTo(BlockPos pos) {
        return mob.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }
}
