package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityBison;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMBisonCalfDefenseGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the calf-defense targeting goal to AM's Bison — see {@link AMBisonCalfDefenseGoal} for
 * the full rationale. AM's own {@code EntityBison.registerGoals} occupies {@code targetSelector}
 * priorities 1 ({@code AIAttackNearPlayers}) and 2 ({@code AnimalAIHurtByTargetNotBaby}),
 * confirmed by direct source read, so priority 3 is free — the same slot
 * {@code AMRhinocerosCalfDefenseGoal}/{@code AMElephantCalfDefenseGoal} use below their own
 * species' primary threat goal.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBison")
public abstract class AMBisonCalfDefenseMixin extends Animal {

    protected AMBisonCalfDefenseMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addCalfDefense(CallbackInfo ci) {
        EntityBison self = (EntityBison) (Object) this;
        this.targetSelector.addGoal(3, new AMBisonCalfDefenseGoal(self));
    }
}
