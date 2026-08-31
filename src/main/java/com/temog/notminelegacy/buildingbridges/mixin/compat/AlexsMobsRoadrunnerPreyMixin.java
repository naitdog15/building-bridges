package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.starfish_studios.naturalist.common.entity.Snake;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityRoadrunner")
public abstract class AlexsMobsRoadrunnerPreyMixin extends Animal {

    @Unique
    private static final ResourceLocation BUILDINGBRIDGES_RATTLESNAKE_ID =
            new ResourceLocation("naturalist", "rattlesnake");

    protected AlexsMobsRoadrunnerPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // FX-07f rivalry re-point: the native target-1 goal is hardcoded to AM's
        // EntityRattlesnake class and went dead when that snake was spawn-suppressed.
        // Same numbers as native (interval 55, mustSee + mustReach), aimed at the
        // canonical naturalist:rattlesnake (rattlesnake only — never the other two
        // Snake-class variants).
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Snake.class, 55, true, true,
                entity -> BUILDINGBRIDGES_RATTLESNAKE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Caterpillar.class, 5, true, false, null));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Snail.class, 5, true, false, null));
    }
}
