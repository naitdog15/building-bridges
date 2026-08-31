package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import net.minecraft.world.entity.Entity;

/**
 * Shared death-roll timing math for {@link EntityCrocodile}, used by both the grip-target model
 * roll ({@code CrocodileDeathRollSpinMixin}) and the grip-target camera roll
 * ({@code CrocodileDeathRollCameraEvents}) so the two effects can never drift out of speed/phase
 * with each other or with the croc's own {@code ModelCrocodile.animate()} keyframe.
 */
public final class CrocodileDeathRollMath {

    private static final float ROLL_DEGREES = 360F * 3F;
    private static final float KEYFRAME_TICKS = 30F;
    private static final float CYCLE_TICKS = 40F;

    /**
     * The croc gripping {@code passenger} via its jaws, if and only if it's currently mid-death-roll
     * ({@code getAnimation() == ANIMATION_DEATHROLL}). Null otherwise (not gripped, gripped by
     * something else, or gripped but not currently rolling).
     */
    public static EntityCrocodile deathRollMountOf(Entity passenger) {
        Entity vehicle = passenger.getVehicle();
        if (!(vehicle instanceof EntityCrocodile croc)) return null;
        return croc.getAnimation() == EntityCrocodile.ANIMATION_DEATHROLL ? croc : null;
    }

    /**
     * Degrees rolled so far this cycle, mirroring {@code ModelCrocodile.animate()}'s own
     * {@code animator.startKeyframe(30); animator.rotate(body, 0, 0, Maths.rad(-360 * 3));} —
     * linear ramp across the first 30 ticks of the 40-tick {@code ANIMATION_DEATHROLL} cycle, then
     * held at the (now visually neutral, integral-multiple-of-360) final value for the remaining 10.
     * Positive magnitude; callers apply the model's own sign convention ({@code -angle}) themselves.
     */
    public static float rollDegrees(EntityCrocodile croc, float partialTick) {
        float tick = (croc.getAnimationTick() % (int) CYCLE_TICKS) + partialTick;
        return tick < KEYFRAME_TICKS ? (tick / KEYFRAME_TICKS) * ROLL_DEGREES : ROLL_DEGREES;
    }

    private CrocodileDeathRollMath() {}
}
