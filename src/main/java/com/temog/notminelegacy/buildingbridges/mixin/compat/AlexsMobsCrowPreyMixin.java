package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityCrow} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsCrowPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityCrow self)) return;
        self.targetSelector.addGoal(5, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Caterpillar.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        self.targetSelector.addGoal(6, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Butterfly.class, 5, true, false,
            target -> !self.isOrderedToSit())));
    }
}
