package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileNestDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileReturnToNestGoal;
import net.minecraft.world.entity.Mob;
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
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityCrocodile} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMCrocodileNestDefenseMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void buildingbridges$addNestDefense(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityCrocodile self)) return;
        self.goalSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, new AMCrocodileReturnToNestGoal(self)));
        self.targetSelector.addGoal(0, SwitchedGoal.on(AmMegafaunaToggle::on, new AMCrocodileNestDefenseGoal(self)));
    }
}
