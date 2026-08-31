package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCapuchinMonkey")
public abstract class AlexsMobsCapuchinMonkeyPreyMixin extends TamableAnimal {

    protected AlexsMobsCapuchinMonkeyPreyMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // CapuchinAIMelee already registered — just add targets
        // Priorities 6+ ensure HurtByTargetGoal (native priority 4) can always interrupt active prey-chasing
        this.targetSelector.addGoal(6, new NearestAttackableTargetGoal<>(this, Caterpillar.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(6, new NearestAttackableTargetGoal<>(this, Butterfly.class, 5, true, false,
            target -> !this.isOrderedToSit()));
    }
}
