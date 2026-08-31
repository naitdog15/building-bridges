package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.starfish_studios.naturalist.common.entity.Bass;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.starfish_studios.naturalist.common.entity.Tortoise;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Alligator")
public abstract class NaturalistAlligatorPreyMixin extends Animal {

    protected NaturalistAlligatorPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addPreyTargets(CallbackInfo ci) {
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Duck.class, 5, true, false, target -> !this.isBaby()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Chicken.class, 5, true, false, target -> !this.isBaby()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Bass.class, 5, true, false, target -> !this.isBaby()));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped at size <= 1 (small/medium) to
        // match catfish_small.json/catfish_medium.json's fears list, which lists naturalist:alligator
        // as a real threat but drops it at the large size.
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, EntityCatfish.class, 5, true, false,
            target -> !this.isBaby() && target instanceof EntityCatfish catfish && catfish.getCatfishSize() <= 1));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Tortoise.class, 5, true, false,
            target -> !this.isBaby() && !(target instanceof TamableAnimal t && t.isTame())));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Rabbit.class, 5, true, false, target -> !this.isBaby()));
    }
}
