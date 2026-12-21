package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.starfish_studios.naturalist.common.entity.Bass;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.starfish_studios.naturalist.common.entity.Tortoise;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} (registerGoals is declared directly there; injecting
 * into a string-targeted {@code Alligator} reference fails at runtime because Mixin's refmap AP
 * does not generate coverage for a vanilla-inherited method reached through a third-party class
 * reference — see {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc for the full
 * rationale). Confirmed via bytecode that {@code Alligator.registerGoals()} unconditionally
 * calls {@code super.registerGoals()} at its very first instruction, so a TAIL inject here still
 * runs after every native goal is registered.
 */
@Mixin(Mob.class)
public abstract class NaturalistAlligatorPreyMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addPreyTargets(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;

        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Duck.class, 5, true, false, target -> !self.isBaby())));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Chicken.class, 5, true, false, target -> !self.isBaby())));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Bass.class, 5, true, false, target -> !self.isBaby())));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped at size <= 1 (small/medium) to
        // match catfish_small.json/catfish_medium.json's fears list, which lists naturalist:alligator
        // as a real threat but drops it at the large size.
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, EntityCatfish.class, 5, true, false,
            target -> !self.isBaby() && target instanceof EntityCatfish catfish && catfish.getCatfishSize() <= 1)));
        self.targetSelector.addGoal(3, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Tortoise.class, 5, true, false,
            target -> !self.isBaby() && !(target instanceof TamableAnimal t && t.isTame()))));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmNatPredationToggle::on, new NearestAttackableTargetGoal<>(self, Rabbit.class, 5, true, false, target -> !self.isBaby())));
    }
}
