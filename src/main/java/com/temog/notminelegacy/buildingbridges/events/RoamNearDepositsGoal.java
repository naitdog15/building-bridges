package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Habitat herding goal: when a firefly strays beyond {@code habitatRadius}
 * blocks of <em>any known deposit</em>, navigate to the nearest one.
 * Hysteresis: stops returning once within ~70% of the radius so vanilla
 * wander can resume inside the habitat.
 *
 * <p>The goal is stateless across fireflies — it queries the global deposit
 * set every check. This means a firefly will herd toward whichever deposit
 * is closest at the moment, encouraging clustering when deposits are
 * grouped together.
 */
public class RoamNearDepositsGoal extends Goal {
    private final PathfinderMob mob;
    private final double habitatRadius;
    private final double habitatRadiusSqr;
    private final double returnRadiusSqr;
    private final double searchRadius;
    private final double speed;

    private BlockPos target;
    private int recheckCooldown;

    public RoamNearDepositsGoal(PathfinderMob mob, double habitatRadius, double speed) {
        this.mob = mob;
        this.habitatRadius = habitatRadius;
        this.habitatRadiusSqr = habitatRadius * habitatRadius;
        // Hysteresis — stop returning once well inside the habitat
        double returnRadius = habitatRadius * 0.7D;
        this.returnRadiusSqr = returnRadius * returnRadius;
        // Sense deposits within this range (3x the habitat radius). Beyond this,
        // the firefly doesn't "see" any deposits and wanders freely.
        this.searchRadius = habitatRadius * 3.0D;
        this.speed = speed;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!FireflyConfig.bridgeEnabled() || habitatRadius <= 0.0D) {
            return false;
        }
        BlockPos nearest = NaturalistFireflyGoopSeeder.findNearestDeposit(
                mob.level(), mob.blockPosition(), searchRadius);
        if (nearest == null) {
            return false;
        }
        double dist = mob.distanceToSqr(nearest.getX() + 0.5D, nearest.getY() + 0.5D, nearest.getZ() + 0.5D);
        if (dist <= habitatRadiusSqr) {
            return false; // already within habitat of some deposit
        }
        this.target = nearest;
        this.recheckCooldown = 0;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!FireflyConfig.bridgeEnabled() || target == null) {
            return false;
        }
        if (--recheckCooldown <= 0) {
            recheckCooldown = 20;
            BlockPos nearest = NaturalistFireflyGoopSeeder.findNearestDeposit(
                    mob.level(), mob.blockPosition(), searchRadius);
            if (nearest == null) {
                return false;
            }
            double nearestDist = mob.distanceToSqr(
                    nearest.getX() + 0.5D, nearest.getY() + 0.5D, nearest.getZ() + 0.5D);
            if (nearestDist <= returnRadiusSqr) {
                return false; // inside habitat — done
            }
            if (!nearest.equals(target)) {
                target = nearest;
                navigateToTarget();
            }
            return true;
        }
        double dist = mob.distanceToSqr(target.getX() + 0.5D, target.getY() + 0.5D, target.getZ() + 0.5D);
        return dist > returnRadiusSqr;
    }

    @Override
    public void start() {
        navigateToTarget();
    }

    @Override
    public void stop() {
        target = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (target != null && mob.getNavigation().isDone()) {
            navigateToTarget();
        }
    }

    private void navigateToTarget() {
        if (target == null) {
            return;
        }
        mob.getNavigation().moveTo(
                target.getX() + 0.5D,
                target.getY() + 0.5D,
                target.getZ() + 0.5D,
                speed
        );
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return false;
    }
}
