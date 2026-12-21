package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.github.alexthe666.alexsmobs.entity.ai.CaimanAIMelee;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCaimanPlainBiteGoal;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces AM's native grab-and-shake {@code CaimanAIMelee} with a plain periodic bite (see
 * {@link AMCaimanPlainBiteGoal}), per explicit user request to give Caiman a straightforward melee
 * attack with a brief mouth-snap animation cue instead of Crocodile-style holding/dragging —
 * explicitly ruled out alongside the death-roll/forced-ride moves added to Alligator this session.
 *
 * <p>Dispatch mixin onto vanilla {@code Mob} — see {@code NaturalistAlligatorNestTargetVetoMixin}'s
 * javadoc for why a string-targeted {@code EntityCaiman} reference fails at runtime.
 */
@Mixin(Mob.class)
public abstract class AMCaimanPlainBiteMixin {

    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$replaceMelee(CallbackInfo ci) {
        if (!(((Object) this) instanceof EntityCaiman self)) return;
        SwitchedGoal.replaceNative(self.goalSelector, goal -> goal instanceof CaimanAIMelee, AmMegafaunaToggle::on);
        self.goalSelector.addGoal(2, SwitchedGoal.on(AmMegafaunaToggle::on, new AMCaimanPlainBiteGoal(self)));
    }
}
