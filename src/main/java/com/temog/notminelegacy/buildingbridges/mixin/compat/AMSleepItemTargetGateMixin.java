package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.events.AlexsMobsSleepBehaviorEvents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave B2: a raccoon or tasmanian devil that BB's sleep goal has asleep does not start walking to a dropped food
 * item. AM's {@code CreatureAITargetItems} lives in the TARGET selector (raccoon priority 1, devil priority 3), so
 * the sleep goal's MOVE flag (a goal-selector flag) does not block it. Its {@code start}/{@code tick} call
 * {@code getNavigation().moveTo}, which would fight {@code EcosystemSleepGoal.holdStill} every tick.
 *
 * <p>HEAD of {@code canUse}: false while {@link AlexsMobsSleepBehaviorEvents#isBbAsleep}. Every other AM mob and
 * every awake raccoon or devil is untouched (the first check is one id-set lookup). An item goal that is already
 * running stops by itself: its {@code canContinueToUse} needs a live path, and {@code holdStill} stops the
 * navigation.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}, method listed under its readable and SRG names
 * ({@code m_8036_}: javap alexsmobs-1.22.9 shows only the SRG name in the shipped jar). The real superclass
 * {@link TargetGoal} gives access to its {@code mob} field (the constructor is discarded). Gated on alexsmobs in
 * {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.ai.CreatureAITargetItems", remap = false)
public abstract class AMSleepItemTargetGateMixin extends TargetGoal {

    protected AMSleepItemTargetGateMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Inject(method = {"canUse", "m_8036_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$noItemHuntWhileAsleep(CallbackInfoReturnable<Boolean> cir) {
        if (AlexsMobsSleepBehaviorEvents.isBbAsleep(this.mob)) {
            cir.setReturnValue(false);
        }
    }
}
