package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.UUID;

/**
 * Temper 2-3 tamed bears join combat when their owner hits something — mirroring
 * the vanilla wolf's OwnerHurtTargetGoal without requiring TamableAnimal.
 *
 * This is a one-shot trigger goal: it detects a new hit via the owner's
 * getLastHurtMobTimestamp(), sets the bear's target, then immediately returns
 * false from canContinueToUse() so BearMeleeAttackGoal takes over movement.
 * Each subsequent owner hit re-fires the goal and switches the target, giving
 * the "always attack the freshest target" behaviour.
 *
 * Sitting order is overridden — the bear rises to defend when the owner attacks.
 * Cubs never join combat.
 */
public class NaturalistBearOwnerHurtTargetGoal extends TargetGoal {

    private static final int SCAN_INTERVAL = 10;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private LivingEntity ownerTarget;
    private int lastHurtMobTimestamp;
    private int scanCooldown;
    private Player cachedOwner;

    public NaturalistBearOwnerHurtTargetGoal(PathfinderMob bear) {
        super(bear, false);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    // Re-use cached owner reference; only call getPlayerByUUID when the reference goes stale.
    private Player freshOwner() {
        if (cachedOwner != null && cachedOwner.isAlive()) return cachedOwner;
        UUID uuid = tame.buildingbridges$getOwnerUUID();
        if (uuid == null) return null;
        if (!(bear.level() instanceof ServerLevel sl)) return null;
        cachedOwner = sl.getPlayerByUUID(uuid);
        return cachedOwner;
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false;
        if (!tame.buildingbridges$isTame()) return false;
        int temper = tame.buildingbridges$getTemper();
        if (temper < 2 || temper > 3) return false;
        // Throttle the expensive owner lookup — a 10-tick lag on owner-assist is imperceptible.
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        Player owner = freshOwner();
        if (owner == null) return false;

        LivingEntity target = owner.getLastHurtMob();
        int timestamp = owner.getLastHurtMobTimestamp();
        if (target == null || timestamp == lastHurtMobTimestamp) return false;
        if (!target.isAlive() || target == bear) return false;
        UUID ownerUUID = tame.buildingbridges$getOwnerUUID();
        if (target instanceof Player p && ownerUUID != null && ownerUUID.equals(p.getUUID())) return false;

        ownerTarget = target;
        return this.canAttack(target, TargetingConditions.DEFAULT);
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot trigger — stop immediately so BearMeleeAttackGoal handles the chase.
        // The bear retains its target; the next owner hit re-fires this goal and
        // may switch the target to whoever was just struck.
        return false;
    }

    @Override
    public void start() {
        // Override sit so the bear rises to fight.
        if (tame.buildingbridges$isOrderedToSit()) {
            tame.buildingbridges$setOrderedToSit(false);
        }
        bear.setTarget(ownerTarget);
        // Trigger NeutralMob anger so the bear shows red-eye texture and
        // continues to pursue even if LOS is briefly broken.
        if (bear instanceof NeutralMob neutral) {
            neutral.startPersistentAngerTimer();
            neutral.setPersistentAngerTarget(ownerTarget.getUUID());
        }
        // Record the timestamp — reuse cachedOwner set during canUse(), no second UUID lookup.
        if (cachedOwner != null) lastHurtMobTimestamp = cachedOwner.getLastHurtMobTimestamp();
        super.start();
    }
}
