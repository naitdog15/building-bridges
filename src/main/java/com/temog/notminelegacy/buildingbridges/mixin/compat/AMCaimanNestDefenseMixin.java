package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanNestDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanReturnToNestGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the proactive nest-defense/return-to-nest goal pair to AM's Caiman — see
 * {@link AMCaimanNestDefenseGoal} for the full rationale. Confirmed via direct source read:
 * EntityCaiman's targetSelector occupies priorities 1,2,3,5 (4 is free) and goalSelector
 * occupies 0-11 (ties at one priority number are already an established native pattern in this
 * exact class, so goalSelector priority 9 — tied with the native swim goal — is used here).
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCaiman")
public abstract class AMCaimanNestDefenseMixin extends TamableAnimal {

    protected AMCaimanNestDefenseMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNestDefense(CallbackInfo ci) {
        EntityCaiman self = (EntityCaiman) (Object) this;
        this.goalSelector.addGoal(9, new AMCaimanReturnToNestGoal(self));
        this.targetSelector.addGoal(4, new AMCaimanNestDefenseGoal(self));
    }
}
