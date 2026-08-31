package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.player.Player;

/**
 * Untamed-jay wariness grafted from Naturalist's {@code BirdAvoidEntityGoal} (FX-07e "missing
 * behaviour" weave) — an unbonded jay is skittish around any nearby player. Exempted the moment
 * it's tamed, mirroring Naturalist dropping its own avoid goal on the tame transition.
 */
public class AMBlueJayAvoidPlayerGoal extends AvoidEntityGoal<Player> {

    private final IAMBlueJayBridge tame;

    public AMBlueJayAvoidPlayerGoal(PathfinderMob jay) {
        super(jay, Player.class, 8.0F, 1.0D, 1.2D);
        this.tame = (IAMBlueJayBridge) jay;
    }

    @Override
    public boolean canUse() {
        return !tame.buildingbridges$isTamed() && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return !tame.buildingbridges$isTamed() && super.canContinueToUse();
    }
}
