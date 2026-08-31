package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Boar;
import com.starfish_studios.naturalist.common.entity.Deer;
import com.starfish_studios.naturalist.common.entity.Moose;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntitySnowLeopard")
public abstract class AlexsMobsSnowLeopardPreyMixin extends Animal {

    protected AlexsMobsSnowLeopardPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Deer.class, 5, true, false, null));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Moose.class, 5, true, false, null));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Boar.class, 5, true, false, null));
        Class<? extends LivingEntity> amMoose = AlexsMobsPreyClassHelper.getMooseClass();
        if (amMoose != null) {
            this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, amMoose, 5, true, false, null));
        }
    }
}
