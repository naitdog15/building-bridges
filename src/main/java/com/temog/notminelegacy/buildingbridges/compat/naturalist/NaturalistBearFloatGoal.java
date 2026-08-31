package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.FloatGoal;

/**
 * Replacement for Naturalist's native {@code Bear$BearFloatGoal}.
 *
 * <h3>Shore-only floating (adults)</h3>
 * Vanilla FloatGoal pushes the entity to the surface whenever any water is present, which
 * causes bears to skate above water rather than wading through it. Instead we suppress
 * FloatGoal in open water and only allow it when the bear is <em>near shore</em> — at least
 * one adjacent horizontal block is non-fluid. In open water gravity + water drag let the
 * bear sink to a natural wading depth; near the bank FloatGoal pushes it to the surface so
 * it can climb out. The block-below-or-above gate is kept to avoid weird bobbing in
 * single-pixel puddles (where all adjacent blocks are land but the water itself has no depth).
 *
 * <h3>Leap suppression (tick)</h3>
 * At the water-land boundary {@code canUse()} becomes false the moment the bear's feet reach
 * dry land, so FloatGoal stops by itself. The {@code tick()} override is a one-tick safety net:
 * {@code jump()} was called on the previous tick and {@code wantedJump} may still be set when
 * the goal is flagged as stopped. We suppress the resulting ground jump if the feet block is
 * already dry.
 *
 * <h3>Dive suppression (canUse)</h3>
 * The goal stands down while the fish-hunt goal is actively diving — the swim AI drives the
 * bear down and a competing upward push causes trampoline bouncing at the
 * {@code isUnderWater()} threshold.
 */
public class NaturalistBearFloatGoal extends FloatGoal {

    private final Mob mob;
    private final IBearTameCompanion bear;

    public NaturalistBearFloatGoal(Mob mob) {
        super(mob);
        this.mob  = mob;
        this.bear = (IBearTameCompanion) mob;
    }

    @Override
    public void tick() {
        // Safety net: if the bear's feet are already on dry ground, the goal is about to stop
        // (canContinueToUse → canUse → false). Don't fire the jump — it would trigger
        // jumpFromGround() (full land leap) instead of the gentle liquid push (+0.04 Y).
        if (mob.onGround() && !mob.isUnderWater()) {
            if (mob.level().getFluidState(mob.blockPosition()).isEmpty()) return;
        }
        super.tick();
    }

    @Override
    public boolean canUse() {
        if (bear.buildingbridges$isDiving()) return false;
        if (!super.canUse()) return false;  // handles isInWater()/isInLava() base check
        if (mob.isBaby()) return true;      // cubs always float like vanilla

        // Emergency: bear is submerged and critically low on air. Surface immediately
        // regardless of shore proximity — without this, open-water bears drown because
        // the nearShore gate below prevents FloatGoal from firing away from the bank.
        if (mob.isUnderWater() && mob.getAirSupply() < mob.getMaxAirSupply() / 2) return true;

        // Fish-hunt approach phase: bear needs to float at the surface in open water to
        // position itself above the fish before diving.  Allow FloatGoal for this phase.
        if (bear.buildingbridges$isApproachingFish()) return true;

        // Adults: only float when near shore. In open water, suppress FloatGoal entirely so
        // the bear physically sinks into the water and wades at body depth. Near the bank
        // (at least one adjacent horizontal block is non-fluid), FloatGoal is allowed so the
        // bear can float up to the surface and climb out.
        BlockPos pos = mob.blockPosition();
        boolean nearShore = mob.level().getFluidState(pos.north()).isEmpty()
                || mob.level().getFluidState(pos.south()).isEmpty()
                || mob.level().getFluidState(pos.east()).isEmpty()
                || mob.level().getFluidState(pos.west()).isEmpty();
        if (!nearShore) return false;

        // Also require meaningful water depth (block above or below is water) so the bear
        // doesn't bob in a single-block-deep puddle whose adjacent blocks are all land.
        return mob.level().isWaterAt(pos.below()) || mob.level().isWaterAt(pos.above());
    }
}
