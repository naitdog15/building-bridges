package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Deer;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityDropBear")
public abstract class AlexsMobsDropBearPreyMixin extends Monster {

    protected AlexsMobsDropBearPreyMixin(EntityType<? extends Monster> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // AIDropMelee already registered on DropBear — just add targets
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Deer.class, 5, true, false, null));
        Class<? extends LivingEntity> kangaroo = AlexsMobsPreyClassHelper.getKangarooClass();
        if (kangaroo != null) {
            this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, kangaroo, 5, true, false,
                target -> !(target instanceof TamableAnimal t && t.isTame())));
        }
    }
}
