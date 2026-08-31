package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import com.starfish_studios.naturalist.common.entity.Bass;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntitySeal")
public abstract class AlexsMobsSealPreyMixin extends Animal {

    protected AlexsMobsSealPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        if (this.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            this.goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.0D, false));
        }
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Bass.class, 5, true, false, null));
        // alexsmobs:catfish is the canonical entity (naturalist:catfish is collision-suppressed
        // and never spawns naturally — see data/buildingbridges/collision/catfish.json), so this
        // must target AM's EntityCatfish, not Naturalist's. Capped at size <= 1 (small/medium) to
        // match catfish_small.json/catfish_medium.json's fears list, which lists alexsmobs:seal as
        // a real threat but drops it at the large size.
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, EntityCatfish.class, 5, true, false,
            target -> target instanceof EntityCatfish catfish && catfish.getCatfishSize() <= 1));
    }
}
