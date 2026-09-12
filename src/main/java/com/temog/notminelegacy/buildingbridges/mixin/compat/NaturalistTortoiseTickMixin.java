package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Tortoise;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.ITortoiseFearWithdraw;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} for Tortoise's per-tick predator-fear scan — see
 * {@code NaturalistTortoiseWithdrawMixin}'s own javadoc for the full feature rationale. {@code
 * aiStep} is a genuine vanilla override and Mixin's refmap AP does not cover a vanilla-inherited
 * method reached through a third-party class reference (see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). Confirmed via bytecode that
 * Tortoise's own {@code aiStep()} unconditionally calls {@code super.aiStep()} (resolving
 * through {@code TamableAnimal} → {@code Animal} → {@code Mob}), so a TAIL inject here still
 * fires every Tortoise tick.
 */
@Mixin(Mob.class)
public abstract class NaturalistTortoiseTickMixin {

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void bb$tickFearScan(CallbackInfo ci) {
        if (!(((Object) this) instanceof Tortoise self)) return;
        ((ITortoiseFearWithdraw) self).buildingbridges$tickFearScan();
    }
}
