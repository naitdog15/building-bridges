package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Firefly;
import com.temog.notminelegacy.buildingbridges.events.NaturalistPredationEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityWarpedToad")
public abstract class AlexsMobsWarpedToadPreyMixin extends TamableAnimal {

    protected AlexsMobsWarpedToadPreyMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // TongueAttack fires on whatever target is set — just add the target goals
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Firefly.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Butterfly.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        if (ModList.get().isLoaded("alexsmobs")) {
            Class<? extends LivingEntity> flyClass = NaturalistPredationEvents.getAmFlyClass();
            if (flyClass != null) {
                this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, flyClass, 5, true, false,
                    target -> !this.isOrderedToSit()));
            }
        }
    }
}
