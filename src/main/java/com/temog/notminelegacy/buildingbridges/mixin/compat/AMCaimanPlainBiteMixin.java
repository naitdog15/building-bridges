package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.github.alexthe666.alexsmobs.entity.ai.CaimanAIMelee;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanPlainBiteGoal;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces AM's native grab-and-shake {@code CaimanAIMelee} with a plain periodic bite (see
 * {@link AMCaimanPlainBiteGoal}), per explicit user request to give Caiman a straightforward melee
 * attack with a brief mouth-snap animation cue instead of Crocodile-style holding/dragging —
 * explicitly ruled out alongside the death-roll/forced-ride moves added to Alligator this session.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCaiman")
public abstract class AMCaimanPlainBiteMixin extends TamableAnimal {

    protected AMCaimanPlainBiteMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void bb$replaceMelee(CallbackInfo ci) {
        EntityCaiman self = (EntityCaiman) (Object) this;
        this.goalSelector.removeAllGoals(goal -> goal instanceof CaimanAIMelee);
        this.goalSelector.addGoal(2, new AMCaimanPlainBiteGoal(self));
    }
}
