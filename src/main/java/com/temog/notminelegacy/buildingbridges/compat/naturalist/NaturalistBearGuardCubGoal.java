package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

import java.util.EnumSet;
import java.util.List;

/**
 * Proactive cub-defense goal for wild adult bears.
 *
 * Distinct from {@link NaturalistBearProtectCubGoal}, which is purely reactive (only fires
 * after a cub has already been hurt). This goal fires pre-emptively: once a cub is detected
 * within CUB_RADIUS, the bear actively scans for illagers and villagers within SCAN_RADIUS
 * and immediately targets the nearest one — no attack on the cub is required first.
 *
 * Temper gate: ≥ 2 — even cautious bears guard their cubs. Temper 4-5 bears are already
 * covered by {@link NaturalistBearThreatTargetGoal}, but this goal provides wider positional
 * coverage (checks proximity to cubs, not just to the bear itself) and a lower temper floor.
 *
 * Wild adults only — tamed bears cap at temper 3 and use DefendOwnerGoal instead.
 */
public class NaturalistBearGuardCubGoal extends TargetGoal {

    private static final double CUB_RADIUS    = 16.0;
    private static final double SCAN_RADIUS   = 20.0;
    private static final int    SCAN_INTERVAL = 20;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity raiderTarget;
    private int scanCooldown;

    public NaturalistBearGuardCubGoal(PathfinderMob bear) {
        super(bear, true);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false;
        if (tame.buildingbridges$isTame()) return false;
        if (tame.buildingbridges$getTemper() < 2) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        // Cubs-nearby check first — skip the expensive raider scan if no cubs present.
        boolean hasCub = !sl.getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            bear.getBoundingBox().inflate(CUB_RADIUS, 8.0, CUB_RADIUS),
            e -> e.isBaby() && e != bear
        ).isEmpty();
        if (!hasCub) return false;

        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            bear.getBoundingBox().inflate(SCAN_RADIUS, 8.0, SCAN_RADIUS),
            e -> e.isAlive() && e != bear && isRaiderOrVillager(e));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }
        raiderTarget = nearest;
        return nearest != null;
    }

    @Override
    public boolean canContinueToUse() { return false; } // fire-and-forget; melee goal takes over

    @Override
    public void start() {
        bear.setTarget(raiderTarget);
        raiderTarget = null;
        super.start();
    }

    private static boolean isRaiderOrVillager(LivingEntity e) {
        EntityType<?> t = e.getType();
        return t == EntityType.PILLAGER
            || t == EntityType.VINDICATOR
            || t == EntityType.EVOKER
            || t == EntityType.VILLAGER;
    }
}
