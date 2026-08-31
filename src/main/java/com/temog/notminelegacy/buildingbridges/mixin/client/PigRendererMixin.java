package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import net.minecraft.client.renderer.entity.PigRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Pig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combines Vanilla Backport (biome-based) and Quark (UUID-based) pig variant textures.
 */
@Mixin(value = PigRenderer.class, priority = 500)
public abstract class PigRendererMixin {

    private static final ResourceLocation VANILLA_PIG =
            new ResourceLocation("textures/entity/pig/pig.png");

    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/Pig;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$combineVariantTextures(Pig pig, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation combined = VariantCombinerHelper.getCombinedPigTexture(pig);
        cir.setReturnValue(combined != null ? combined : VANILLA_PIG);
    }
}
