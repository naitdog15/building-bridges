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

import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders a honey-smear overlay on the Naturalist Bear's snout after it eats
 * honey. The overlay texture ({@code naturalist:textures/entity/bear/bear_honey_snout.png})
 * is a 128×128 RGBA sheet that is transparent everywhere except the UV regions
 * corresponding to the snout and nose bones, so only those faces show amber honey.
 *
 * <p>Active conditions:
 * <ul>
 *   <li>While actively chewing: {@code Bear.isEating()} == true (EAT_COUNTER driven by our goals)
 *   <li>After devouring honey: {@code buildingbridges$isHoneyed()} == true (600-tick / 30 s server countdown, persisted in NBT)
 * </ul>
 *
 * <p>Uses {@link GeoRenderer#reRender} to re-draw the full model mesh with the
 * overlay texture and {@code entityTranslucentCull} blending, exactly mirroring
 * how Alex's Mobs' {@code LayerGrizzlyHoney} works.
 */
public class BearHoneySnoutLayer<T extends GeoAnimatable> extends GeoRenderLayer<T> {

    @SuppressWarnings("removal")
    private static final ResourceLocation HONEY_SNOUT_TEXTURE =
        new ResourceLocation("naturalist:textures/entity/bear/bear_honey_snout.png");

    /**
     * Shared grace-period map: entityId → world game time when eatingHoney was last true.
     * Game time (not entity tickCount) prevents ID-reuse false-positives — a freshly spawned
     * bear that reuses a recycled ID has a current game time far ahead of the stale value, so
     * the grace check can never falsely trigger for it. Exposed to NaturalistBearModelMixin
     * for the same 3-tick bridge on the texture swap.
     */
    public static final ConcurrentHashMap<Integer, Long> LAST_EAT_HONEY_TICK = new ConcurrentHashMap<>();
    /** Ticks to keep showing the overlay after eating stops, bridging the IS_HONEYED sync lag. */
    public static final long GRACE_TICKS = 3;

    public BearHoneySnoutLayer(GeoRenderer<T> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, T animatable, BakedGeoModel bakedModel,
            RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
            float partialTick, int packedLight, int packedOverlay) {

        if (!(animatable instanceof com.starfish_studios.naturalist.common.entity.Bear bear)) return;

        int  id  = bear.getId();
        long now = bear.level().getGameTime();

        boolean honeyed     = (bear instanceof IBearTameCompanion tame) && tame.buildingbridges$isHoneyed();
        boolean eatingHoney = bear.isEating()
                && bear.getMainHandItem().is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS);

        if (eatingHoney) {
            LAST_EAT_HONEY_TICK.put(id, now);
        } else if (honeyed) {
            LAST_EAT_HONEY_TICK.remove(id); // IS_HONEYED has taken over; grace no longer needed
        }
        Long lastEatTick = LAST_EAT_HONEY_TICK.get(id);
        boolean inGrace = !honeyed && !eatingHoney
                && lastEatTick != null && (now - lastEatTick) < GRACE_TICKS;

        if (!honeyed && !eatingHoney && !inGrace) {
            LAST_EAT_HONEY_TICK.remove(id);
            return;
        }

        RenderType overlayType = RenderType.entityTranslucentCull(HONEY_SNOUT_TEXTURE);
        VertexConsumer overlayBuffer = bufferSource.getBuffer(overlayType);

        renderer.reRender(bakedModel, poseStack, bufferSource, animatable,
            overlayType, overlayBuffer, partialTick, packedLight, packedOverlay,
            1f, 1f, 1f, 1f);
    }
}
