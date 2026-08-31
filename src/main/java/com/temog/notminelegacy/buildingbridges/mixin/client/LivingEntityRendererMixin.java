package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Injects into LivingEntityRenderer.isShaking() to trigger the Hoglin-style
 * wobble animation when an animal is converting its herd variant texture.
 * Only affects entities tracked by the herd conversion system.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(method = "isShaking", at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$shakeOnHerdConversion(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (VariantCombinerHelper.isConverting(entity)) {
            cir.setReturnValue(true);
        }
    }
}
