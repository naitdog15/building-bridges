package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.BearBerrySnoutLayer;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.BearHoneySnoutLayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * Registers our honey render layers onto the Naturalist BearRenderer.
 *
 * BearHoneySnoutLayer — re-renders the full model mesh with bear_honey_snout.png
 *   (transparent everywhere except the snout/nose UV regions) as a translucent
 *   overlay while the bear is eating or honeyed.
 *
 * Note: item-in-mouth (honey bottle / honeycomb) is handled by Naturalist's own
 *   renderRecursively override at the snout bone — no separate item layer needed.
 */
@Mixin(targets = "com.starfish_studios.naturalist.client.renderer.BearRenderer", remap = false)
public class NaturalistBearRendererMixin {

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void buildingbridges$addHoneyLayers(EntityRendererProvider.Context context, CallbackInfo ci) {
        @SuppressWarnings("unchecked")
        GeoEntityRenderer<com.starfish_studios.naturalist.common.entity.Bear> self =
            (GeoEntityRenderer<com.starfish_studios.naturalist.common.entity.Bear>)(Object) this;
        self.addRenderLayer(new BearBerrySnoutLayer<>(self));  // berry first — honey renders on top
        self.addRenderLayer(new BearHoneySnoutLayer<>(self));
    }
}
