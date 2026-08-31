package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;

/**
 * Temper 4-5 wild bears target honey-holding players with high probability.
 *
 * BearTemptGoal cannot be mixined (inner class crash) so instead we preempt it:
 * once this goal sets the player as the bear's attack target, the native
 * BearMeleeAttackGoal (higher-priority MOVE flag) takes the movement lock and
 * BearTemptGoal is naturally starved. On the same tick the mixin's aiStep guard
 * calls setSniffing(false) to kill the sniff animation immediately.
 *
 * The goal exits immediately after setting the target (canContinueToUse = false)
 * so the attack AI can run uninterrupted.
 */
public class NaturalistBearHoneyAggroTargetGoal extends TargetGoal {

    private static final int    SCAN_INTERVAL = 30;   // check every 1.5 s
    private static final double SCAN_RADIUS   = 12.0; // blocks
    private static final float  AGGRO_CHANCE  = 0.85F;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private Player aggroTarget;
    private int scanCooldown;

    public NaturalistBearHoneyAggroTargetGoal(PathfinderMob bear) {
        super(bear, false);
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
        if (tame.buildingbridges$getTemper() < 4) return false;
        if (!(bear.level() instanceof ServerLevel)) return false;

        Player nearest = bear.level().getNearestPlayer(bear, SCAN_RADIUS);
        if (nearest == null || !nearest.isAlive()) return false;
        if (!playerHoldsHoney(nearest)) return false;
        if (bear.getRandom().nextFloat() > AGGRO_CHANCE) return false;

        aggroTarget = nearest;
        return this.canAttack(nearest, TargetingConditions.DEFAULT);
    }

    @Override
    public boolean canContinueToUse() {
        return false; // fire-and-forget: set target once, attack AI takes over
    }

    @Override
    public void start() {
        bear.setTarget(aggroTarget);
        aggroTarget = null;
        super.start();
    }

    private static boolean playerHoldsHoney(Player p) {
        return p.getItemInHand(InteractionHand.MAIN_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS)
            || p.getItemInHand(InteractionHand.OFF_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS);
    }
}
