package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.events.AlexsMobsSleepBehaviorEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave B2: a raccoon or tasmanian devil that BB's sleep goal has asleep does not pick new prey. Without this, the
 * sleep goal's {@code combat_target} wake would end the nap whenever prey came into range:
 * <ul>
 *   <li>the devil's native {@code NearestAttackableTargetGoal<Animal>} (chicken / rabbit) uses {@code mustSee = false}
 *       and a 32-block follow range, so it would sense a coop through walls;</li>
 *   <li>the BB prey mixins' targets are duck / rabbit / kangaroo / jerboa for the devil, and caterpillar / firefly /
 *       butterfly / snail for the raccoon.</li>
 * </ul>
 * A sleeping predator does not hunt.
 *
 * <p>HEAD of vanilla {@code NearestAttackableTargetGoal.canUse} (remapped through the refmap): false only while
 * {@link AlexsMobsSleepBehaviorEvents#isBbAsleep}. For every other mob (Naturalist deer and lizard included) the cost
 * is one id-set lookup ({@code CacSleepSync.isAsleep}), which is false for nearly every mob, and nothing changes.
 * {@code HurtByTargetGoal} is a different class and still works, so a sleeper that is hit wakes (damage trigger) and
 * strikes back as before. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class AMSleepPreyTargetGateMixin extends TargetGoal {

    protected AMSleepPreyTargetGateMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true, require = 0)
    private void bb$noPreyWhileAsleep(CallbackInfoReturnable<Boolean> cir) {
        if (AlexsMobsSleepBehaviorEvents.isBbAsleep(this.mob)) {
            cir.setReturnValue(false);
        }
    }
}
