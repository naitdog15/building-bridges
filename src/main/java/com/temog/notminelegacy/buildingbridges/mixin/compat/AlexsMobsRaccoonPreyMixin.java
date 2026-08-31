package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Firefly;
import com.starfish_studios.naturalist.common.entity.Snail;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityRaccoon")
public abstract class AlexsMobsRaccoonPreyMixin extends TamableAnimal {

    protected AlexsMobsRaccoonPreyMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (this.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            this.goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.0D, false));
        }
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Caterpillar.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Firefly.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Butterfly.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Snail.class, 5, true, false,
            target -> !this.isOrderedToSit()));
    }
}
