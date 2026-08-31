package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityManedWolf")
public abstract class AlexsMobsManedWolfPreyMixin extends Animal {

    protected AlexsMobsManedWolfPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (this.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2D, false));
        }
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Rabbit.class, 5, true, false, null));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Caterpillar.class, 5, true, false, null));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Snail.class, 5, true, false, null));
        Class<? extends LivingEntity> jerboa = AlexsMobsPreyClassHelper.getJerboaClass();
        if (jerboa != null) {
            this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, jerboa, 5, true, false, null));
        }
    }
}
