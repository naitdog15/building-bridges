package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntitySnowLeopard;
import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Moose;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntitySnowLeopard} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsSnowLeopardPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntitySnowLeopard self)) return;
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Deer.class, 5, true, false, null)));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Moose.class, 5, true, false, null)));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Boar.class, 5, true, false, null)));
        Class<? extends LivingEntity> amMoose = AlexsMobsPreyClassHelper.getMooseClass();
        if (amMoose != null) {
            self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, amMoose, 5, true, false, null)));
        }
    }
}
