package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * Stripped-down melee goal for passive mobs (Bird, Dragonfly) that lack the
 * ATTACK_DAMAGE attribute. Applies a fixed damage amount directly instead of
 * routing through {@code doHurtTarget}, which would throw on a missing attribute.
 */
public class NaturalistInsectPeckGoal extends MeleeAttackGoal {
    private final float damage;

    public NaturalistInsectPeckGoal(PathfinderMob mob, double speedModifier, float damage) {
        super(mob, speedModifier, false);
        this.damage = damage;
    }

    @Override
    protected void checkAndPerformAttack(LivingEntity target, double distanceSq) {
        double reach = this.getAttackReachSqr(target);
        if (distanceSq <= reach && this.getTicksUntilNextAttack() <= 0) {
            this.resetAttackCooldown();
            this.mob.swing(InteractionHand.MAIN_HAND);
            target.hurt(this.mob.damageSources().mobAttack(this.mob), this.damage);
        }
    }
}
