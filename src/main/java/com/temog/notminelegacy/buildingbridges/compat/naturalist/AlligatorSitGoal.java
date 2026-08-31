package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Tamed-Alligator sit toggle — mirrors vanilla {@code SitWhenOrderedToGoal}'s behaviour, but
 * cannot reuse that class directly (it requires a {@code TamableAnimal} instance and Alligator
 * isn't one — see {@link INaturalistAlligatorBridge}).
 *
 * <p><b>Known limitation:</b> this is a behaviour-only sit (stops navigation, holds position) —
 * Alligator has no sitting <em>pose</em> infrastructure at all (unlike vanilla {@code
 * TamableAnimal#setInSittingPose}, which Alligator doesn't inherit). Adding a visual crouch would
 * require a new GeckoLib animation clip + controller state, which is out of scope for this
 * behavioural bridge — flagged in the handoff doc as a follow-up if visual parity is wanted.
 */
public class AlligatorSitGoal extends Goal {

    private final Alligator alligator;
    private final INaturalistAlligatorBridge bridge;

    public AlligatorSitGoal(Alligator alligator) {
        this.alligator = alligator;
        this.bridge = (INaturalistAlligatorBridge) alligator;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return bridge.buildingbridges$isTame() && bridge.buildingbridges$isOrderedToSit();
    }

    @Override
    public boolean canContinueToUse() {
        return bridge.buildingbridges$isOrderedToSit();
    }

    @Override
    public void start() {
        alligator.getNavigation().stop();
    }

    @Override
    public void tick() {
        alligator.getNavigation().stop();
    }
}
