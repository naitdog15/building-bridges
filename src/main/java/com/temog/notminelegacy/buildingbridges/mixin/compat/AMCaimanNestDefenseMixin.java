package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanNestDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanReturnToNestGoal;
import net.minecraft.world.entity.Mob;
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
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityCaiman} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMCaimanNestDefenseMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNestDefense(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityCaiman self)) return;
        self.goalSelector.addGoal(9, SwitchedGoal.on(AmMegafaunaToggle::on, new AMCaimanReturnToNestGoal(self)));
        self.targetSelector.addGoal(4, SwitchedGoal.on(AmMegafaunaToggle::on, new AMCaimanNestDefenseGoal(self)));
    }
}
