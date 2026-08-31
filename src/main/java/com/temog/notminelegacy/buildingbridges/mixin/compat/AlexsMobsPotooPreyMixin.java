package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Firefly;
import com.temog.notminelegacy.buildingbridges.events.NaturalistPredationEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityPotoo")
public abstract class AlexsMobsPotooPreyMixin extends Animal {

    protected AlexsMobsPotooPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // AIMelee already registered on Potoo — just add targets
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Firefly.class, 5, true, false, null));
        if (ModList.get().isLoaded("alexsmobs")) {
            Class<? extends LivingEntity> fly = NaturalistPredationEvents.getAmFlyClass();
            if (fly != null) {
                this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, fly, 5, true, false, null));
            }
        }
    }
}
