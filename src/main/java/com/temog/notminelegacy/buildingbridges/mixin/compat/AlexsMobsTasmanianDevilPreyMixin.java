package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityTasmanianDevil;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityTasmanianDevil} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsTasmanianDevilPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityTasmanianDevil self)) return;
        if (self.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            self.goalSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new MeleeAttackGoal(self, 1.2D, true)));
        }
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Duck.class, 5, true, false, null)));
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Rabbit.class, 5, true, false, null)));
        Class<? extends LivingEntity> kangaroo = AlexsMobsPreyClassHelper.getKangarooClass();
        if (kangaroo != null) {
            self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, kangaroo, 5, true, false,
                target -> !(target instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()))));
        }
        Class<? extends LivingEntity> jerboa = AlexsMobsPreyClassHelper.getJerboaClass();
        if (jerboa != null) {
            self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, jerboa, 5, true, false, null)));
        }
    }
}
