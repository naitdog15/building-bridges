package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityDropBear;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityDropBear} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsDropBearPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityDropBear self)) return;
        // AIDropMelee already registered on DropBear — just add targets
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Deer.class, 5, true, false, null)));
        Class<? extends LivingEntity> kangaroo = AlexsMobsPreyClassHelper.getKangarooClass();
        if (kangaroo != null) {
            self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, kangaroo, 5, true, false,
                target -> !(target instanceof TamableAnimal t && t.isTame()))));
        }
    }
}
