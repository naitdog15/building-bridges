package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityBaldEagle;
import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.starfish_studios.naturalist.common.entity.Bass;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityBaldEagle} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AlexsMobsBaldEaglePreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityBaldEagle self)) return;
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Duck.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Rabbit.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Bass.class, 5, true, false,
            target -> !self.isOrderedToSit())));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped to size == 0 (small only) —
        // a bald eagle's catch, per catfish_small.json's fears list.
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, EntityCatfish.class, 5, true, false,
            target -> !self.isOrderedToSit()
                && target instanceof EntityCatfish catfish && catfish.getCatfishSize() == 0)));
        Class<? extends LivingEntity> jerboa = AlexsMobsPreyClassHelper.getJerboaClass();
        if (jerboa != null) {
            self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, jerboa, 5, true, false,
                target -> !self.isOrderedToSit())));
        }
    }
}
