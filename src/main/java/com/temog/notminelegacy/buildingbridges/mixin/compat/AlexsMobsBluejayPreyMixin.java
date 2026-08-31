package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Butterfly;
import com.starfish_studios.naturalist.common.entity.Caterpillar;
import com.starfish_studios.naturalist.common.entity.Snail;
import com.temog.notminelegacy.buildingbridges.ecosystem.goal.EcosystemSmallPreyTargetGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBlueJay")
public abstract class AlexsMobsBluejayPreyMixin extends Animal {

    protected AlexsMobsBluejayPreyMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNaturalistPrey(CallbackInfo ci) {
        // BlueJayAIMelee already registered — just add targets
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Caterpillar.class, 5, true, false, null));
        this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, Butterfly.class, 5, true, false, null));
        this.targetSelector.addGoal(5, new NearestAttackableTargetGoal<>(this, Snail.class, 5, true, false, null));
        // data/buildingbridges/ecosystem/blue_jay.json's small_prey (fly/dragonfly/cockroach/
        // leafcutter_ant) alongside — not replacing — the hardcoded goals above, so editing that
        // JSON actually changes hunt behaviour.
        this.targetSelector.addGoal(6, new EcosystemSmallPreyTargetGoal(this, 5));
    }
}
