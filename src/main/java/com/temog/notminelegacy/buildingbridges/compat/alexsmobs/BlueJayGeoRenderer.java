package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.client.model.ModelRaccoon;
import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * GeckoLib renderer bridge for AM's canonical blue jay, driven by {@link BlueJayGeoModel}
 * (Naturalist's shared bird geometry/animations). Invoked directly as a static helper by
 * {@code AMBlueJayRendererMixin} — mirrors {@code CubRenderer.renderBaby(...)}'s lazy-init
 * cached-singleton pattern.
 *
 * <p>{@code GeoEntityRenderer<T extends Entity & GeoAnimatable>}'s class-level bound can't be
 * satisfied by {@code EntityBlueJay} at compile time — AM's class only becomes
 * {@code GeoAnimatable} at class-load time via {@code AMBlueJayBridgeMixin}, not as a declared
 * interface this module can see. A RAW {@code GeoEntityRenderer} doesn't work either: GeckoLib's
 * own {@code GeoEntityRenderer<T>} and {@code GeoRenderer<T>} declare {@code getAnimatable()}
 * with different erased return types ({@code Entity} vs {@code GeoAnimatable}), which only
 * conflicts when the class is used raw (no type witness at all) — a real bridge-method clash,
 * not a warning. So this stays a genuinely generic class (matching how Naturalist's own
 * {@code BirdRenderer extends GeoEntityRenderer<Bird>} is declared, just with {@code T} left
 * open instead of fixed to a real GeoAnimatable class), and the one unchecked step is an
 * intersection-type cast of the actual jay to {@code Entity & GeoAnimatable} in
 * {@link #renderBlueJay} — valid Java, and correct at runtime once the mixin has added the
 * interface.
 *
 * <p>The shiny (glow-berry bonded) overlay is a second full render pass with
 * {@link BlueJayGeoModel}'s alternate texture and a translucent render type, rather than a
 * {@code GeoRenderLayer} — avoids depending on {@code reRender}'s exact overload, at the cost of
 * one extra small-mesh draw call while a jay is bonded. The overlay texture itself carries its
 * own baked-in alpha (see {@code tools/generate_bluejay_shiny_overlay.py}), so there's no
 * runtime pulsing to wire up — a deliberate simplification versus AM's original per-frame
 * {@code sin(ageInTicks*0.3)} pulse.
 *
 * <p>{@link #preRender} restores AM's own {@code RenderBlueJay.scale()} raccoon-riding
 * positioning — cancelling {@code LivingEntityRenderer.render()} at HEAD (see
 * {@code AMBlueJayRendererMixin}) skips that method entirely, and nothing else positions a
 * jay riding a raccoon: {@code EntityRaccoon} doesn't override passenger-attachment/
 * {@code positionRider}, so all of the perch positioning (including the raccoon's own
 * beg/stand/sit pose) lived solely in that one now-bypassed method. Ported verbatim.
 */
public class BlueJayGeoRenderer<T extends Entity & GeoAnimatable> extends GeoEntityRenderer<T> {

    private static BlueJayGeoRenderer<?> instance;

    public BlueJayGeoRenderer(EntityRendererProvider.Context context) {
        super(context, BlueJayGeoModel.forRenderer());
        this.shadowRadius = 0.3F;
    }

    /** Clear the cached renderer so the next render re-bakes from current resources. */
    public static void invalidate() {
        instance = null;
    }

    /** Render a blue jay with Naturalist's GeckoLib bird model, lazily building the renderer. */
    public static void renderBlueJay(EntityBlueJay jay, float entityYaw, float partialTick,
                                      PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        // Valid once AMBlueJayBridgeMixin has added GeoAnimatable to EntityBlueJay at class-load
        // time — the compiler can't see that interface declared on EntityBlueJay's own class
        // file, so this cast is an explicit, correct assertion of that runtime fact.
        renderTyped((Entity & GeoAnimatable) jay, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Entity & GeoAnimatable> void renderTyped(
            T jay, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        BlueJayGeoRenderer<T> renderer = (BlueJayGeoRenderer<T>) instance;
        if (renderer == null) {
            Minecraft mc = Minecraft.getInstance();
            renderer = new BlueJayGeoRenderer<>(new EntityRendererProvider.Context(
                    mc.getEntityRenderDispatcher(), mc.getItemRenderer(), mc.getBlockRenderer(),
                    mc.getEntityRenderDispatcher().getItemInHandRenderer(), mc.getResourceManager(),
                    mc.getEntityModels(), mc.font));
            instance = renderer;
        }
        renderer.render(jay, entityYaw, partialTick, poseStack, buffer, packedLight);

        if (((EntityBlueJay) (Entity) jay).getFeedTime() > 0) {
            BlueJayGeoModel.SHINY_PASS.set(true);
            try {
                renderer.render(jay, entityYaw, partialTick, poseStack, buffer, packedLight);
            } finally {
                BlueJayGeoModel.SHINY_PASS.set(false);
            }
        }
    }

    /**
     * Ported verbatim from AM's {@code RenderBlueJay.scale(EntityBlueJay, PoseStack, float)} —
     * same translate math, same source fields (all public on {@code EntityRaccoon}), just
     * relocated to GeckoLib's equivalent pre-render hook since {@code scale()} itself never
     * runs anymore (see class javadoc).
     */
    @Override
    public void preRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                           MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                           float partialTick, int packedLight, int packedOverlay,
                           float red, float green, float blue, float alpha) {
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);

        if (!(animatable instanceof EntityBlueJay jay)) return;
        if (!jay.isPassenger() || !(jay.getVehicle() instanceof EntityRaccoon raccoon)) return;

        EntityRenderer<?> raccoonRenderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(raccoon);
        if (!(raccoonRenderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) return;
        if (!(livingRenderer.getModel() instanceof ModelRaccoon raccoonModel)) return;

        float begProgress = raccoon.prevBegProgress + (raccoon.begProgress - raccoon.prevBegProgress) * partialTick;
        float standProgress0 = raccoon.prevStandProgress + (raccoon.standProgress - raccoon.prevStandProgress) * partialTick;
        float sitProgress = raccoon.prevSitProgress + (raccoon.sitProgress - raccoon.prevSitProgress) * partialTick;
        float standProgress = Math.max(Math.max(begProgress, standProgress0) - sitProgress, 0);
        poseStack.translate(0F, -1.03F - sitProgress * 0.01F, 0F);
        Vec3 vec = raccoonModel.getRidingPosition(new Vec3(0, 0, -0.1F + standProgress * 0.1F));
        poseStack.translate(vec.x, vec.y, vec.z);
    }

    @Override
    public RenderType getRenderType(T animatable, ResourceLocation textureLocation,
                                     MultiBufferSource bufferSource, float partialTick) {
        if (BlueJayGeoModel.SHINY_PASS.get()) {
            return RenderType.entityTranslucent(textureLocation);
        }
        return RenderType.entityCutoutNoCull(textureLocation);
    }
}
