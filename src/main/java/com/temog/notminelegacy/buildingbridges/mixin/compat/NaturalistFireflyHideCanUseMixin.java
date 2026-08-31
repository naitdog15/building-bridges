package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gates Naturalist's FireflyHideInGrassGoal.canUse() at night.
 *
 * <p>Naturalist's original behavior fires when the firefly is being sun-burned
 * (i.e. exposed to direct sunlight during day). The user wants fireflies to
 * also occasionally try hiding at night — but rarely, on a 5% roll.
 *
 * <p>If the original {@code canUse()} returned true (it's day, sun-burning),
 * we don't interfere. If it returned false, we override at night with a
 * configurable chance.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Firefly$FireflyHideInGrassGoal")
public abstract class NaturalistFireflyHideCanUseMixin extends MoveToBlockGoal {

    public NaturalistFireflyHideCanUseMixin(PathfinderMob mob, double speed, int range, int verticalRange) {
        super(mob, speed, range, verticalRange);
    }

    @Inject(method = "canUse", at = @At("RETURN"), cancellable = true, remap = false)
    private void buildingbridges$nightHideRoll(CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            return; // already passing (daytime sun-burn case)
        }
        Level level = this.mob.level();
        if (level.isDay()) {
            return; // not night, leave as-is
        }
        double chance = FireflyConfig.NIGHT_HIDE_CHANCE.get();
        if (chance <= 0.0D) {
            return;
        }
        // Naturalist short-circuited at night (isSunBurnTick is false) so super's
        // cooldown wasn't decremented. Drive super's standard cooldown + nearest
        // target search ourselves so the goal can still find a valid target.
        if (!super.canUse()) {
            return; // no valid target nearby OR still on cooldown
        }
        if (level.random.nextDouble() < chance) {
            cir.setReturnValue(Boolean.TRUE);
        }
    }
}
