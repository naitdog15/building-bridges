package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import net.minecraft.client.renderer.entity.CowRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Cow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combines Vanilla Backport (biome-based) and Quark (UUID-based) cow variant textures.
 * Priority 500 ensures this mixin is applied after VB's and Quark's.
 */
@Mixin(value = CowRenderer.class, priority = 500)
public abstract class CowRendererMixin {

    /** Vanilla fallback texture (same as CowRenderer.COW_LOCATION). */
    private static final ResourceLocation VANILLA_COW =
            new ResourceLocation("textures/entity/cow/cow.png");

    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/Cow;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$combineVariantTextures(Cow cow, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation combined = VariantCombinerHelper.getCombinedCowTexture(cow);
        cir.setReturnValue(combined != null ? combined : VANILLA_COW);
    }
}
