package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileNestDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileReturnToNestGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the proactive nest-defense/return-to-nest goal pair to AM's Crocodile — see
 * {@link AMCrocodileNestDefenseGoal} for the full rationale. AM's own {@code EntityCrocodile}
 * fully occupies targetSelector priorities 1-6 and goalSelector priorities 0,1,2,4,5,6,7,
 * confirmed by direct source read, so priority 0 (targetSelector) and 3 (goalSelector) are the
 * free slots used here.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCrocodile")
public abstract class AMCrocodileNestDefenseMixin extends TamableAnimal {

    protected AMCrocodileNestDefenseMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addNestDefense(CallbackInfo ci) {
        EntityCrocodile self = (EntityCrocodile) (Object) this;
        this.goalSelector.addGoal(3, new AMCrocodileReturnToNestGoal(self));
        this.targetSelector.addGoal(0, new AMCrocodileNestDefenseGoal(self));
    }
}
