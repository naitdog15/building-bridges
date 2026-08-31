package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;

/**
 * Replaces Alligator's native water-ambush-only player-hunting goal (isInWater()-gated, effectively
 * 16-block vanilla FOLLOW_RANGE) with AM Crocodile's unconditional 80-block hunt (land or water),
 * per explicit user request/sign-off to widen Alligator's aggression to match Crocodile — this is
 * a deliberate difficulty change, not a default; do not silently graft this onto other species.
 * The native goal is removed by {@code NaturalistAlligatorTargetOverhaulMixin} before this one is
 * added at the same targetSelector priority.
 *
 * <p>The "10" constructor arg is vanilla's random check-interval throttle, not a search radius
 * (matches the native goal's own convention) — actual range comes from {@link #getFollowDistance()}
 * below, overridden to 80 blocks (Crocodile's own value) instead of vanilla's default FOLLOW_RANGE.
 */
public class AlligatorPlayerHuntGoal extends NearestAttackableTargetGoal<Player> {

    private static final double HUNT_RANGE = 80D;

    private final Alligator alligator;

    public AlligatorPlayerHuntGoal(Alligator alligator) {
        super(alligator, Player.class, 10, true, false, null);
        this.alligator = alligator;
    }

    @Override
    protected double getFollowDistance() {
        return HUNT_RANGE;
    }

    @Override
    public boolean canUse() {
        return !alligator.isBaby()
                && !((INaturalistAlligatorBridge) alligator).buildingbridges$isTame()
                && alligator.level().getDifficulty() != Difficulty.PEACEFUL
                && super.canUse();
    }
}
