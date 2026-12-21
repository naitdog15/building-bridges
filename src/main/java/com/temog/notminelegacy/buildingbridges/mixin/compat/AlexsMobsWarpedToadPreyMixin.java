package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityWarpedToad;
import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Firefly;
import com.temog.notminelegacy.buildingbridges.events.NaturalistPredationEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityWarpedToad} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsWarpedToadPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityWarpedToad self)) return;
        // TongueAttack fires on whatever target is set — just add the target goals
        self.targetSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Firefly.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        self.targetSelector.addGoal(2, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Butterfly.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        if (ModList.get().isLoaded("alexsmobs")) {
            Class<? extends LivingEntity> flyClass = NaturalistPredationEvents.getAmFlyClass();
            if (flyClass != null) {
                self.targetSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, flyClass, 5, true, false,
                    target -> !self.isOrderedToSit())));
            }
        }
    }
}
