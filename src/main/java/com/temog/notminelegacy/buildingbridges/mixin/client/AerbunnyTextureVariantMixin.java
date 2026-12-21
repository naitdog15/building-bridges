package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.aetherteam.aether.entity.passive.Aerbunny;
import com.temog.notminelegacy.noaddedsugar.compat.aether.NasAerbunnyVariantAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import com.temog.notminelegacy.buildingbridges.config.toggle.AerbunnyOverhaulToggle;
import com.temog.notminelegacy.noaddedsugar.config.NoAddedSugarConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Selects one of 7 texture variants for the Aerbunny based on the server-stored
 * variant index (synced via EntityData by AerbunnyVariantDataMixin). Wild Aerbunnies
 * get a UUID-derived index on first join; bred babies inherit a parent's variant.
 */
@OnlyIn(Dist.CLIENT)
@Mixin(targets = "com.aetherteam.aether.client.renderer.entity.AerbunnyRenderer", remap = false)
public abstract class AerbunnyTextureVariantMixin {

    private static final ResourceLocation[] BUILDINGBRIDGES_VARIANTS = {
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/cold.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/blue.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/golden.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/green.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/pink.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/purple.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/storm.png"),
    };

    private static final ResourceLocation[] BUILDINGBRIDGES_BABY_VARIANTS = {
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_cold.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_blue.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_golden.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_green.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_pink.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_purple.png"),
        new ResourceLocation("noaddedsugar", "textures/entity/aerbunny/baby_storm.png"),
    };

    @Inject(
        method = "getTextureLocation(Lcom/aetherteam/aether/entity/passive/Aerbunny;)Lnet/minecraft/resources/ResourceLocation;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void buildingbridges$selectVariantTexture(
            Aerbunny entity, CallbackInfoReturnable<ResourceLocation> cir) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        int idx = ((NasAerbunnyVariantAccess) entity).noAddedSugar$getAerbunnyVariant();
        ResourceLocation[] variants = entity.isBaby() ? BUILDINGBRIDGES_BABY_VARIANTS : BUILDINGBRIDGES_VARIANTS;
        cir.setReturnValue(variants[Math.floorMod(idx, variants.length)]);
    }
}
