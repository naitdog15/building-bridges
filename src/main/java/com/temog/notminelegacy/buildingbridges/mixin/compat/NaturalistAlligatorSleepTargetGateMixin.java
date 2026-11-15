package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.events.NaturalistSleepBehaviorEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave 3b/3c: a Naturalist alligator that BB's sleep goal has asleep acquires no new target by sight. Without this the
 * sleep goal's entry gate ("busy:target") and its {@code combat_target} wake would keep the alligator awake almost
 * everywhere:
 * <ul>
 *   <li>BB's {@code AlligatorPlayerHuntGoal} hunts any survival player in line of sight within 80 blocks;</li>
 *   <li>Naturalist's own targets (egg-box nest defence, {@code alligator_hostiles}: deer / snake / frog / shoebill) and
 *       BB's {@code NaturalistAlligatorPreyMixin} targets (duck, chicken, bass, catfish, tortoise, rabbit) and
 *       {@code AlligatorNestRaiderPreemptGoal} all extend {@code NearestAttackableTargetGoal}.</li>
 * </ul>
 * A sleeping predator does not hunt; it wakes by the profile's player proximity / noise / damage triggers, and its
 * target goals resume at once. {@code HurtByTargetGoal} (Naturalist {@code BabyHurtByTargetGoal}) and BB's
 * {@code AlligatorOwnerDefenseGoal} are other classes and stay live (tamed alligators never BB-sleep anyway).
 *
 * <p>HEAD of vanilla {@code NearestAttackableTargetGoal.canUse} (remapped through the refmap, as
 * {@code AMSleepPreyTargetGateMixin}, which covers the Alex's Mobs sleepers and is gated on alexsmobs; this one is gated
 * on naturalist by the {@code Naturalist*} name rule). A subclass that calls {@code super.canUse()} (the BB alligator
 * goals) passes through this head too. Cost for every other mob: one id-set lookup ({@code CacSleepSync.isAsleep}).
 */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class NaturalistAlligatorSleepTargetGateMixin extends TargetGoal {

    protected NaturalistAlligatorSleepTargetGateMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Inject(method = "canUse", at = @At("HEAD"), cancellable = true, require = 0)
    private void bb$noTargetWhileAlligatorAsleep(CallbackInfoReturnable<Boolean> cir) {
        if (NaturalistSleepBehaviorEvents.isBbAsleepAlligator(this.mob)) {
            cir.setReturnValue(false);
        }
    }
}
