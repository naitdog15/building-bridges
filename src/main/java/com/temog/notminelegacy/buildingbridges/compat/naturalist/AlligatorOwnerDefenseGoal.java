package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.UUID;

/**
 * Tamed-Alligator owner defense — a single combined goal covering both directions vanilla
 * splits into two ({@code OwnerHurtByTargetGoal}/{@code OwnerHurtTargetGoal}), since neither can
 * be reused directly (both require a {@code TamableAnimal} instance). Registered at
 * targetSelector priority 0, ahead of the native egg-defense predicate at priority 1 — mirrors
 * AM Crocodile's own priority ordering of owner-goals (2,3) above general targeting (4,5,6).
 * Modeled directly on {@code NaturalistBearOwnerHurtTargetGoal}'s cached-owner-lookup shape.
 */
public class AlligatorOwnerDefenseGoal extends TargetGoal {

    private static final int SCAN_INTERVAL = 10;

    private final Alligator alligator;
    private final INaturalistAlligatorBridge bridge;
    private LivingEntity resolvedTarget;
    private int hurtByTimestamp;
    private int hurtTimestamp;
    private int scanCooldown;
    private Player cachedOwner;

    public AlligatorOwnerDefenseGoal(Alligator alligator) {
        super(alligator, false);
        this.alligator = alligator;
        this.bridge = (INaturalistAlligatorBridge) alligator;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    private Player freshOwner() {
        if (cachedOwner != null && cachedOwner.isAlive()) return cachedOwner;
        UUID uuid = bridge.buildingbridges$getOwnerUUID();
        if (uuid == null) return null;
        if (!(alligator.level() instanceof ServerLevel sl)) return null;
        cachedOwner = sl.getPlayerByUUID(uuid);
        return cachedOwner;
    }

    @Override
    public boolean canUse() {
        if (!bridge.buildingbridges$isTame()) return false;
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        Player owner = freshOwner();
        if (owner == null) return false;

        LivingEntity hurtBy = owner.getLastHurtByMob();
        int hurtByStamp = owner.getLastHurtByMobTimestamp();
        if (hurtBy != null && hurtBy != alligator && hurtBy.isAlive() && hurtByStamp != hurtByTimestamp
                && canAttack(hurtBy, TargetingConditions.DEFAULT)) {
            resolvedTarget = hurtBy;
            return true;
        }

        LivingEntity hurt = owner.getLastHurtMob();
        int hurtStamp = owner.getLastHurtMobTimestamp();
        if (hurt != null && hurt != alligator && hurt.isAlive() && hurtStamp != hurtTimestamp
                && canAttack(hurt, TargetingConditions.DEFAULT)) {
            resolvedTarget = hurt;
            return true;
        }

        return false;
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot trigger, same shape as the bear precedent — stop immediately so the
        // alligator's own native CloseMeleeAttackGoal handles the actual chase/attack.
        return false;
    }

    @Override
    public void start() {
        if (bridge.buildingbridges$isOrderedToSit()) {
            bridge.buildingbridges$setOrderedToSit(false);
        }
        alligator.setTarget(resolvedTarget);
        if (cachedOwner != null) {
            hurtByTimestamp = cachedOwner.getLastHurtByMobTimestamp();
            hurtTimestamp = cachedOwner.getLastHurtMobTimestamp();
        }
        super.start();
    }
}
