package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Tortoise;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityKomodoDragon")
public abstract class AlexsMobsKomodoDragonPreyMixin extends TamableAnimal {

    protected AlexsMobsKomodoDragonPreyMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Deer.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Tortoise.class, 5, true, false,
            target -> !this.isOrderedToSit() && !(target instanceof TamableAnimal t && t.isTame())));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Boar.class, 5, true, false,
            target -> !this.isOrderedToSit()));
    }
}
