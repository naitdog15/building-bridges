package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Renders a berry-juice overlay on the Naturalist Bear's snout after it eats berries.
 *
 * Active conditions (mirrors BearHoneySnoutLayer pattern):
 *   - While actively chewing a berry: Bear.isEating() == true AND MAINHAND is in bear_berry_items
 *   - After devouring a berry: buildingbridges$isBerried() == true (120-tick countdown, NBT-persisted)
 *
 * Texture: buildingbridges:textures/entity/bear/bear_berry_snout.png
 * The texture should be a 128x128 RGBA sheet transparent everywhere except the snout/nose
 * UV regions, tinted pink/purple to represent berry juice.
 */
public class BearBerrySnoutLayer<T extends GeoAnimatable> extends GeoRenderLayer<T> {

    @SuppressWarnings("removal")
    private static final ResourceLocation BERRY_SNOUT_TEXTURE =
        new ResourceLocation("buildingbridges", "textures/entity/bear/bear_berry_snout.png");

    public BearBerrySnoutLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, T animatable, BakedGeoModel bakedModel,
            RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
            float partialTick, int packedLight, int packedOverlay) {

        if (!(animatable instanceof com.starfish_studios.naturalist.common.entity.Bear bear)) return;

        boolean berried      = (bear instanceof IBearTameCompanion tame) && tame.buildingbridges$isBerried();
        boolean eatingBerry  = bear.isEating()
                && bear.getMainHandItem().is(NaturalistBearDevourHoneyGoal.BEAR_BERRY_ITEMS);

        if (!berried && !eatingBerry) return;

        RenderType overlayType = RenderType.entityTranslucentCull(BERRY_SNOUT_TEXTURE);
        VertexConsumer overlayBuffer = bufferSource.getBuffer(overlayType);

        renderer.reRender(bakedModel, poseStack, bufferSource, animatable,
            overlayType, overlayBuffer, partialTick, packedLight, packedOverlay,
            1f, 1f, 1f, 1f);
    }
}
