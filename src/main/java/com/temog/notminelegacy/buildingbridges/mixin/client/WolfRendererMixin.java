package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies a ritual-forced (or Masquerade-forced) reskin texture to a wolf, mirroring
 * CowRendererMixin/PigRendererMixin/ChickenRendererMixin's hook into the same
 * VariantCombinerHelper service.
 *
 * <p>Unlike those three, this mixin does NOT unconditionally cancel the injection. Vanilla's own
 * {@code WolfRenderer#getTextureLocation(Wolf)} isn't a single fixed texture — it branches on
 * {@code isTame()}/{@code isAngry()} to choose between the tame, angry and default wolf textures —
 * so forcing a fallback the way the other three do would flatten every un-overridden wolf to one
 * texture regardless of its tame/angry state. Only cancelling when
 * {@link VariantCombinerHelper#getCombinedWolfTexture} actually resolves an override leaves
 * vanilla's branch intact otherwise.
 */
@Mixin(value = WolfRenderer.class, priority = 500)
public abstract class WolfRendererMixin {

    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/Wolf;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$combineVariantTextures(Wolf wolf, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation combined = VariantCombinerHelper.getCombinedWolfTexture(wolf);
        if (combined != null) {
            cir.setReturnValue(combined);
        }
    }
}
