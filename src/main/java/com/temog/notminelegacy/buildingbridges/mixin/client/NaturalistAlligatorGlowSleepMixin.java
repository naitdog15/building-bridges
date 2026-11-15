package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepClientCache;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;

/**
 * Wave 3b/3c: hides the Naturalist alligator's emissive eye while it is BB-asleep with closed eyes. Its renderer adds an
 * {@code AutoGlowingGeoLayer} drawing {@code naturalist:textures/entity/alligator/alligator_glowmask.png}, whose only 5
 * opaque texels (5..9, 20) are the open eye. Left alone, that {@code RenderType.eyes} pass would draw the bright open eye
 * over the closed lid of {@code CacSleepEyesLayer}. Same rule as {@code AMRaccoonEyesLayerSleepMixin}.
 *
 * <p>Target: GeckoLib 4.8.2 {@code AutoGlowingGeoLayer.render(PoseStack, GeoAnimatable, BakedGeoModel, RenderType,
 * MultiBufferSource, VertexConsumer, float, int, int)} (javap geckolib-forge-1.20.1-4.8.2; GeckoLib's own name, never
 * obfuscated). The class serves every GeckoLib glow layer in the pack, so the check is cheap and narrow: an Entity
 * whose type is exactly {@code naturalist:alligator} (type looked up once), then the client config, then the synced
 * asleep state. Every other mob renders as before.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}; client only; gated on naturalist by the
 * {@code Naturalist*} name rule (GeckoLib is a hard dependency of Naturalist).
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer", remap = false)
public abstract class NaturalistAlligatorGlowSleepMixin {

    @Unique private static final ResourceLocation BB$ALLIGATOR = new ResourceLocation("naturalist", "alligator");
    @Unique private static volatile EntityType<?> bb$alligatorType;

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;Lsoftware/bernie/geckolib/cache/object/BakedGeoModel;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/VertexConsumer;FII)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$noGlowWhileAsleep(PoseStack poseStack, GeoAnimatable animatable, BakedGeoModel bakedModel,
                                      RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                                      float partialTick, int packedLight, int packedOverlay, CallbackInfo ci) {
        try {
            if (!(animatable instanceof Entity e)) return;
            EntityType<?> type = bb$alligatorType;
            if (type == null) {
                if (!ForgeRegistries.ENTITY_TYPES.containsKey(BB$ALLIGATOR)) return;
                type = ForgeRegistries.ENTITY_TYPES.getValue(BB$ALLIGATOR);
                if (type == null) return;
                bb$alligatorType = type;
            }
            if (e.getType() != type) return;
            if (AmNatSleepClientConfig.animEnabled() && AmNatSleepClientConfig.closedEyes()
                    && CacSleepClientCache.isAsleep(e)) {
                ci.cancel();
            }
        } catch (Throwable ignored) {
            // cosmetic: keep the glow
        }
    }
}
