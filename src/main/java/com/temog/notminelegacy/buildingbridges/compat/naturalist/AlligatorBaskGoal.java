package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Ambient idle-sunning goal, modeled on Alex's Mobs Crocodile's own basking behavior — an in-place
 * pause, not a travel-to-a-block goal. Pairs with the vanilla-amphibious swim overhaul
 * ({@code NaturalistAlligatorSwimMixin} / {@code AlligatorSwimMoveControl}) to give the Alligator
 * an idle "sunning" beat that also blocks other movement goals from firing while it's active.
 *
 * <p><b>Hysteresis (2nd revision).</b> The first revision was a flat 1-in-1200-per-tick chance
 * with no cooldown or "swum recently enough" gate. This revision ports {@code
 * EntityCrocodile.tick()}'s real coupling: a post-bask cooldown (so it doesn't immediately re-bask)
 * and a hard cutoff if it's been dry too long ({@code swimTimer < -1000}, tracked in
 * {@code NaturalistAlligatorSwimMixin}) — forces it back into the water periodically regardless of
 * how much bask duration is left. Wild-only, matching Crocodile's own {@code !isTame()} gate.
 */
public class AlligatorBaskGoal extends Goal {

    private final Alligator alligator;

    public AlligatorBaskGoal(Alligator alligator) {
        this.alligator = alligator;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    private IAlligatorSwimAnim anim() {
        return (IAlligatorSwimAnim) alligator;
    }

    @Override
    public boolean canUse() {
        return !alligator.isBaby()
                && !((INaturalistAlligatorBridge) alligator).buildingbridges$isTame()
                && alligator.getTarget() == null
                && !alligator.isInWater()
                && alligator.onGround()
                && alligator.getNavigation().isDone()
                && anim().buildingbridges$getBaskingTimer() == 0;
    }

    @Override
    public void start() {
        anim().buildingbridges$setBasking(true);
        anim().buildingbridges$setBaskingTimer(1000 + alligator.getRandom().nextInt(750));
    }

    @Override
    public boolean canContinueToUse() {
        return alligator.getTarget() == null
                && anim().buildingbridges$getBaskingTimer() > 0
                && anim().buildingbridges$getSwimTimer() >= -1000;
    }

    @Override
    public void tick() {
        int timer = anim().buildingbridges$getBaskingTimer();
        if (timer > 0) {
            anim().buildingbridges$setBaskingTimer(timer - 1);
        }
    }

    @Override
    public void stop() {
        anim().buildingbridges$setBasking(false);
        anim().buildingbridges$setBaskingTimer(-2000 - alligator.getRandom().nextInt(750));
    }
}
