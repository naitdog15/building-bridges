package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Tamed temper-3 bears protect nearby baby bears from their attackers.
 *
 * Deliberately ignores the sit order — cub protection overrides owner commands.
 * Never targets the bear's own owner, even if the owner struck the cub.
 * Temper 1-2 bears are too passive to react; only temper 3 bears defend.
 */
public class NaturalistBearProtectCubGoal extends TargetGoal {

    private static final double CUB_SCAN_RADIUS  = 20.0;
    private static final long   RECENT_HURT_TICKS = 100L; // ~5 seconds

    private static final int SCAN_INTERVAL = 20; // 1 s between full entity scans

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity cubAttacker;
    private int scanCooldown;

    public NaturalistBearProtectCubGoal(PathfinderMob bear) {
        super(bear, false);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false; // cubs don't defend other cubs
        if (!tame.buildingbridges$isTame()) return false;
        if (tame.buildingbridges$getTemper() < 3) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        long gameTime = bear.level().getGameTime();
        UUID ownerUUID = tame.buildingbridges$getOwnerUUID();

        List<com.starfish_studios.naturalist.common.entity.Bear> cubs = sl.getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            bear.getBoundingBox().inflate(CUB_SCAN_RADIUS, 8.0, CUB_SCAN_RADIUS),
            cub -> cub.isBaby()
                && cub.getLastHurtByMob() != null
                && gameTime - cub.getLastHurtByMobTimestamp() < RECENT_HURT_TICKS
        );

        for (var cub : cubs) {
            LivingEntity attacker = cub.getLastHurtByMob();
            if (attacker == null || !attacker.isAlive() || attacker == bear) continue;
            if (attacker instanceof com.starfish_studios.naturalist.common.entity.Bear) continue;

            if (this.canAttack(attacker, TargetingConditions.DEFAULT)) {
                cubAttacker = attacker;
                // Owner hitting a cub is the one exception where a tamed bear retaliates
                // against its owner. Signal a brief override window via the mixin.
                if (attacker instanceof Player p && ownerUUID != null && ownerUUID.equals(p.getUUID())) {
                    tame.buildingbridges$startCubProtect();
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public void start() {
        // Protecting cubs overrides sit — bear disobeys and rises.
        if (tame.buildingbridges$isOrderedToSit()) {
            tame.buildingbridges$setOrderedToSit(false);
        }
        bear.setTarget(cubAttacker);
        super.start();
    }
}
