package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Holds a tamed blue jay grounded and still while the owner has ordered it to sit.
 *
 * The jay has no native "sit" pose (unlike Bear/vanilla tameables) — sitting here just means
 * forcing {@code setFlying(false)} and halting navigation every tick. The GeckoLib render bridge
 * (see {@code AMBlueJayBridgeMixin}'s animation predicate) separately plays Naturalist's
 * {@code animation.sf_nba.bird.sit} clip while {@code buildingbridges$isOrderedToSit()} is true,
 * so the command has a real visual payoff.
 *
 * Claims MOVE so wander/tempt/follow/scatter goals can't run concurrently.
 *
 * Interaction controls (set in AMBlueJayBridgeMixin.mobInteract):
 *   Plain RMC (bare hand, owner) = mount on shoulder
 *   Shift + RMC (bare hand, owner) = toggle sit / wander
 */
public class AMBlueJaySitGoal extends Goal {

    private final PathfinderMob jay;
    private final EntityBlueJay amJay;
    private final IAMBlueJayBridge tame;

    public AMBlueJaySitGoal(PathfinderMob jay) {
        this.jay = jay;
        this.amJay = (EntityBlueJay) jay;
        this.tame = (IAMBlueJayBridge) jay;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return tame.buildingbridges$isTamed() && tame.buildingbridges$isOrderedToSit() && !jay.isVehicle();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        amJay.setFlying(false);
        jay.getNavigation().stop();
    }

    @Override
    public void tick() {
        amJay.setFlying(false);
        jay.getNavigation().stop();
    }

    @Override
    public void stop() {
        jay.getNavigation().stop();
    }
}
