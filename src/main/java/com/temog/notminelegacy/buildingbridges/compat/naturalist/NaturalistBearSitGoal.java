package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Holds a tamed bear in the native SIT pose while the owner has ordered it to sit.
 *
 * Calls setSitting(true) to drive the bear's "animation.sf_nba.bear.sit" GeckoLib
 * animation (upright, butt on ground). If the bear was naturally sleeping when the
 * command fires, setSleeping(false) wakes it first so the sleep pose doesn't override.
 *
 * Claims MOVE + JUMP so pathfinding, wander, and melee goals cannot run concurrently.
 * The native BearSleepGoal is also blocked because it uses MOVE.
 *
 * Interaction controls (set in NaturalistBearTamingMixin.mobInteract):
 *   Plain RMC      = toggle sit / follow
 *   Sneak + RMC    = mount
 */
public class NaturalistBearSitGoal extends Goal {

    private final PathfinderMob bear;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private final IBearTameCompanion tame;

    public NaturalistBearSitGoal(PathfinderMob bear) {
        this.bear    = bear;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) bear;
        this.tame    = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return tame.buildingbridges$isTame()
            && tame.buildingbridges$isOrderedToSit()
            && !bear.isVehicle();
    }

    @Override
    public boolean canContinueToUse() {
        return tame.buildingbridges$isTame()
            && tame.buildingbridges$isOrderedToSit()
            && !bear.isVehicle();
    }

    @Override
    public void start() {
        // Wake the bear if it was naturally sleeping so the sleep pose doesn't conflict.
        if (natBear.isSleeping()) natBear.setSleeping(false);
        natBear.setSitting(true);
        bear.getNavigation().stop();
    }

    @Override
    public void tick() {
        // Maintain the sit state every tick. Other goals or state changes can
        // briefly clear it; this ensures the pose stays consistent while sitting.
        if (!natBear.isSitting()) natBear.setSitting(true);
        bear.getNavigation().stop();
    }

    @Override
    public void stop() {
        natBear.setSitting(false);
        bear.getNavigation().stop();
    }
}
