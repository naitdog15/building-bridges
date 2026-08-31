package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Second half of the grafted Naturalist water-drinking pair (see {@link IElephantBridge}):
 * once {@link AMElephantMoveToWaterGoal} has parked the elephant at the shore and set the
 * drinking flag, this goal holds it there for {@link IElephantBridge#DRINK_DURATION_TICKS},
 * facing the water.
 *
 * <p>Naturalist's commented-out {@code ElephantDrinkWaterGoal} only looked at the water for
 * 150 ticks (its {@code elephant.water} GeckoLib clip was never wired either). The port adds
 * the presentation the scaffold never got, in AM's own Citadel vocabulary:
 * <ul>
 *   <li><b>Sip loop</b> — {@code ANIMATION_EAT} (trunk curls to mouth — how elephants actually
 *       drink) restarted whenever the entity is animation-idle, ≈5 sips per drink. Citadel
 *       auto-syncs each animation start to clients, so nothing extra is networked.</li>
 *   <li><b>Per-sip feedback</b> — a generic-drink cue + splash particles on the water surface
 *       at the sip's swallow frame (tick 17, the same frame AM's item-eat swallows on).</li>
 *   <li><b>Post-drink shower</b> — real elephants drink and then spray; if the elephant is
 *       wearing a wallow dirt coat when the drink <em>completes</em>, it washes off with a
 *       splash burst (consistent with the wallow rule that water contact cleans).</li>
 * </ul>
 *
 * <p>A completed drink applies the 3–5-minute thirst cooldown; an interrupted one applies the
 * short retry cooldown. Both paths clear the drinking flag and the remembered water block, so
 * the pair can never wedge (the scaffold's stuck-state bug).
 */
public class AMElephantDrinkWaterGoal extends Goal {

    /** AM's ANIMATION_EAT swallow frame — the tick its own item-eat applies effects on. */
    private static final int SIP_SWALLOW_TICK = 17;

    private final EntityElephant elephant;
    private final IElephantBridge bridge;
    private int drinkTicks;

    public AMElephantDrinkWaterGoal(EntityElephant elephant) {
        this.elephant = elephant;
        this.bridge = (IElephantBridge) elephant;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!bridge.buildingbridges$isDrinking()) return false;
        BlockPos waterPos = bridge.buildingbridges$getWaterPos();
        if (waterPos == null
                || elephant.distanceToSqr(Vec3.atCenterOf(waterPos)) > IElephantBridge.DRINK_ENGAGE_DIST_SQ
                || !elephant.level().getFluidState(waterPos).is(Fluids.WATER)
                || elephant.getTarget() != null
                || elephant.getControllingPassenger() != null
                || elephant.getControllingVillager() != null) {
            // Stale hand-off (walked-off shore, drained pool, combat, mounted) — reset cleanly.
            bridge.buildingbridges$setDrinking(false);
            bridge.buildingbridges$setWaterPos(null);
            bridge.buildingbridges$setDrinkCooldown(IElephantBridge.DRINK_RETRY_COOLDOWN);
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return drinkTicks > 0
                && bridge.buildingbridges$getWaterPos() != null
                && elephant.getTarget() == null
                && elephant.getControllingPassenger() == null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        // The swallow frame is a single-tick window; the default every-other-tick goal
        // cadence would skip it half the time.
        return true;
    }

    @Override
    public void start() {
        drinkTicks = IElephantBridge.DRINK_DURATION_TICKS;
        elephant.getNavigation().stop();
        lookAtWater();

        // Herd drinking: announce the drink to every elephant in caravan range — elephants
        // drink together. Each joiner re-broadcasts when its own drink starts, refreshing
        // stragglers whose approach failed; elephants resting off a completed drink ignore
        // the prompt (see promptSocialDrink), which is what terminates the chain.
        BlockPos waterPos = bridge.buildingbridges$getWaterPos();
        if (waterPos != null) {
            double r = IElephantBridge.HERD_DRINK_RADIUS;
            for (EntityElephant other : elephant.level().getEntitiesOfClass(EntityElephant.class,
                    elephant.getBoundingBox().inflate(r, r / 2.0D, r))) {
                if (other != elephant) {
                    ((IElephantBridge) other).buildingbridges$promptSocialDrink(waterPos);
                }
            }
        }
    }

    @Override
    public void tick() {
        drinkTicks--;
        lookAtWater();

        // Restart the trunk-sip whenever the elephant is animation-idle. The entity's own
        // random trumpet also fires only on NO_ANIMATION, and goals tick before the entity
        // body, so during a drink this claims the slot first.
        if (elephant.getAnimation() == IAnimatedEntity.NO_ANIMATION) {
            elephant.setAnimation(EntityElephant.ANIMATION_EAT);
        }

        if (elephant.getAnimation() == EntityElephant.ANIMATION_EAT
                && elephant.getAnimationTick() == SIP_SWALLOW_TICK) {
            elephant.playSound(SoundEvents.GENERIC_DRINK, 1.0F, 0.6F + elephant.getRandom().nextFloat() * 0.2F);
            BlockPos waterPos = bridge.buildingbridges$getWaterPos();
            if (waterPos != null && elephant.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SPLASH,
                        waterPos.getX() + 0.5D, waterPos.getY() + 0.9D, waterPos.getZ() + 0.5D,
                        8, 0.3D, 0.05D, 0.3D, 0.1D);
            }
        }
    }

    @Override
    public void stop() {
        boolean completed = drinkTicks <= 0;
        bridge.buildingbridges$setDrinking(false);
        bridge.buildingbridges$setWaterPos(null);
        // Drop any lingering herd prompt too — after a COMPLETED drink it must not bypass the
        // fresh 3–5-min cooldown (that would ping-pong the herd at the pond forever); after an
        // interruption the next herd member to start drinking re-issues it anyway.
        bridge.buildingbridges$clearSocialDrinkHint();
        bridge.buildingbridges$setDrinkCooldown(completed
                ? IElephantBridge.DRINK_COOLDOWN_BASE + elephant.getRandom().nextInt(IElephantBridge.DRINK_COOLDOWN_BONUS)
                : IElephantBridge.DRINK_RETRY_COOLDOWN);

        // Post-drink trunk shower: a full drink rinses off a wallow dirt coat.
        if (completed && bridge.buildingbridges$isDirty()) {
            bridge.buildingbridges$setDirtyTicks(0);
            elephant.playSound(SoundEvents.GENERIC_SPLASH, 1.0F, 1.0F);
            if (elephant.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.SPLASH,
                        elephant.getX(), elephant.getY() + elephant.getBbHeight() * 0.8D, elephant.getZ(),
                        40, 1.2D, 0.6D, 1.2D, 0.15D);
            }
        }
    }

    private void lookAtWater() {
        BlockPos waterPos = bridge.buildingbridges$getWaterPos();
        if (waterPos != null) {
            elephant.getLookControl().setLookAt(Vec3.atCenterOf(waterPos));
        }
    }
}
