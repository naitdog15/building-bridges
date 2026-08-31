package com.temog.notminelegacy.buildingbridges.mixin.common;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels FireflyBlockEntity.tick() entirely.
 *
 * The tick drives two things we don't want: (a) spawnParticles() which emits
 * TF firefly particles ~once per 20 ticks per block — multiplies badly in
 * clusters; and (b) yaw/glow state updates that feed only the animated BER
 * (already cancelled by TwilightForestFireflyRendererMixin). Cutting the tick
 * is safe because the block renders via our static JSON model (RenderShape.MODEL
 * from TwilightForestFireflyRenderShapeMixin) and has no server-side tick.
 */
@Mixin(targets = "twilightforest.block.entity.FireflyBlockEntity", remap = false)
public abstract class TwilightForestFireflyBlockEntityMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$cancelTick(CallbackInfo ci) {
        ci.cancel();
    }
}
