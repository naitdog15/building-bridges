package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.github.alexthe666.alexsmobs.entity.EntitySeal;
import com.starfish_studios.naturalist.common.entity.Bass;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntitySeal} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsSealPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntitySeal self)) return;
        if (self.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            self.goalSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new MeleeAttackGoal(self, 1.0D, false)));
        }
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Bass.class, 5, true, false, null)));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped at size <= 1 (small/medium) to
        // match catfish_small.json/catfish_medium.json's fears list, which lists alexsmobs:seal as
        // a real threat but drops it at the large size.
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, EntityCatfish.class, 5, true, false,
            target -> target instanceof EntityCatfish catfish && catfish.getCatfishSize() <= 1)));
    }
}
