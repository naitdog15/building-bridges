package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.starfish_studios.naturalist.common.entity.Bass;
import com.starfish_studios.naturalist.common.entity.Duck;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AlexsMobsPreyClassHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBaldEagle")
public abstract class AlexsMobsBaldEaglePreyMixin extends TamableAnimal {

    protected AlexsMobsBaldEaglePreyMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Duck.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Rabbit.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Bass.class, 5, true, false,
            target -> !this.isOrderedToSit()));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped to size == 0 (small only) —
        // a bald eagle's catch, per catfish_small.json's fears list.
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, EntityCatfish.class, 5, true, false,
            target -> !this.isOrderedToSit()
                && target instanceof EntityCatfish catfish && catfish.getCatfishSize() == 0));
        Class<? extends LivingEntity> jerboa = AlexsMobsPreyClassHelper.getJerboaClass();
        if (jerboa != null) {
            this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, jerboa, 5, true, false,
                target -> !this.isOrderedToSit()));
        }
    }
}
