package com.temog.notminelegacy.buildingbridges.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "twilightforest.client.renderer.tileentity.FireflyTileEntityRenderer")
public abstract class TwilightForestFireflyRendererMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$skipAnimatedFireflyRender(CallbackInfo ci) {
        ci.cancel();
    }
}
