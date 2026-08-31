package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import net.minecraft.client.renderer.entity.ChickenRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.animal.Chicken;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combines Vanilla Backport (biome-based) and Quark (UUID-based) chicken variant textures.
 */
@Mixin(value = ChickenRenderer.class, priority = 500)
public abstract class ChickenRendererMixin {

    private static final ResourceLocation VANILLA_CHICKEN =
            new ResourceLocation("textures/entity/chicken.png");

    @Inject(method = "getTextureLocation(Lnet/minecraft/world/entity/animal/Chicken;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private void notMineLegacy$combineVariantTextures(Chicken chicken, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation combined = VariantCombinerHelper.getCombinedChickenTexture(chicken);
        cir.setReturnValue(combined != null ? combined : VANILLA_CHICKEN);
    }
}
