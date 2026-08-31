package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.UUID;

/**
 * All tamed Naturalist Bears defend their owner: when the owning player is
 * hurt by a LivingEntity, the bear retaliates against that attacker.
 *
 * Deliberately ignores the sit order: owner under attack overrides commands.
 * Never targets the owner themselves regardless of how the target was set.
 * Cubs do not defend — they are not strong enough.
 *
 * Mirrors OwnerHurtByTargetGoal without requiring TamableAnimal.
 */
public class NaturalistBearDefendOwnerGoal extends TargetGoal {

    private static final int SCAN_INTERVAL = 10; // ticks between getPlayerByUUID lookups

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity ownerAttacker;
    private int lastHurtTimestamp;
    private int scanCooldown;

    public NaturalistBearDefendOwnerGoal(PathfinderMob bear) {
        super(bear, false);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false; // cubs don't defend the owner
        if (!tame.buildingbridges$isTame()) return false;
        // Throttle the UUID lookup — owner being hurt is a rare event; 10-tick lag is fine.
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        // Sit order is NOT checked here: defense overrides the sit command.

        UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
        if (ownerUUID == null) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        Player owner = sl.getPlayerByUUID(ownerUUID);
        if (owner == null || !owner.isAlive()) return false;

        LivingEntity attacker = owner.getLastHurtByMob();
        int timestamp = owner.getLastHurtByMobTimestamp();
        if (attacker == null || timestamp == lastHurtTimestamp) return false;
        if (!attacker.isAlive() || attacker == bear) return false;
        // Never retaliate against another Naturalist Bear.
        if (attacker instanceof com.starfish_studios.naturalist.common.entity.Bear) return false;
        // Never retaliate against the owner — owner-hits are handled separately
        // in the taming mixin (raise temper, stay tamed).
        if (attacker instanceof Player p && ownerUUID.equals(p.getUUID())) return false;

        ownerAttacker = attacker;
        return this.canAttack(attacker, TargetingConditions.DEFAULT);
    }

    @Override
    public void start() {
        // Defending the owner overrides sit — bear disobeys and rises.
        if (tame.buildingbridges$isOrderedToSit()) {
            tame.buildingbridges$setOrderedToSit(false);
        }
        bear.setTarget(ownerAttacker);
        // Trigger NeutralMob anger so the bear shows the angry (red-eye) texture
        // and is treated as hostile for the duration of the pursuit.
        if (bear instanceof net.minecraft.world.entity.NeutralMob neutral) {
            neutral.startPersistentAngerTimer();
            neutral.setPersistentAngerTarget(ownerAttacker.getUUID());
        }
        UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
        if (ownerUUID != null && bear.level() instanceof ServerLevel sl) {
            Player owner = sl.getPlayerByUUID(ownerUUID);
            if (owner != null) lastHurtTimestamp = owner.getLastHurtByMobTimestamp();
        }
        super.start();
    }
}
