package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Closed-eyes layer for the vanilla-renderer (Citadel model) Alex's Mobs sleepers that BB puts to sleep (wave B2:
 * raccoon, tasmanian devil). The vanilla {@link RenderLayer} counterpart of the GeckoLib {@code CacSleepEyesLayer}
 * (same pattern as AM's own {@code LayerTigerEyes}). While the synced BB asleep state ({@link CacSleepClientCache})
 * is set, it re-renders the parent model, already posed by the sleep pose this frame, once more with an eyelid
 * overlay. The overlay is transparent everywhere except the lids, with the same size and UV layout as the base.
 *
 * <p><b>Texture rule.</b> From the mob's CURRENT base texture ({@code getTextureLocation}):
 * {@code alexsmobs:textures/entity/<rel>.png} -&gt;
 * {@code buildingbridges:textures/entity/am/sleep/<rel with every '/' replaced by '_'>_eyes_closed.png}, e.g.
 * {@code raccoon.png} -&gt; {@code raccoon_eyes_closed.png}, {@code raccoon_rigby.png} -&gt;
 * {@code raccoon_rigby_eyes_closed.png}, {@code tasmanian_devil.png} -&gt; {@code tasmanian_devil_eyes_closed.png}.
 * A missing overlay file draws nothing. The verdict is cached per base texture and re-made after
 * {@link #RECHECK_NANOS}, so a texture added by a resource pack shows up without a restart.
 *
 * <p><b>Why an overlay and not a whole-texture swap</b> (the rhino/elephant precedent,
 * {@code RenderRhinocerosSleepTextureMixin}). A swap needs one full repaint per base texture and replaces whatever
 * the renderer picked. For the raccoon that would silently drop the name-tag "Rigby" skin unless every variant got its
 * own swap. A future AM texture update would also go stale against a frozen copy. The overlay follows whatever
 * base the renderer picked this frame and stays correct for every variant that has a lid file. Variants without
 * one simply keep open eyes.
 *
 * <p>Render type {@code entityCutoutNoCull}: the same type as the base pass (vanilla {@code EntityModel} default),
 * so the coplanar lid faces win the LEQUAL depth test. It keeps the base pass' packed light and hurt-flash overlay
 * (non-emissive). Invisible mobs draw nothing. Attached by {@code mixin/client/AM*RendererSleepEyesMixin}
 * (renderer constructor TAIL). Client only. Every failure is swallowed (cosmetic).
 */
@OnlyIn(Dist.CLIENT)
public class AmSleepEyesLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

    private static final String AM_NAMESPACE = "alexsmobs";
    private static final String BASE_PREFIX = "textures/entity/";
    private static final String BASE_SUFFIX = ".png";
    private static final String OVERLAY_PREFIX = "textures/entity/am/sleep/";
    private static final String OVERLAY_SUFFIX = "_eyes_closed.png";
    private static final long RECHECK_NANOS = 5_000_000_000L;

    private record Verdict(@Nullable ResourceLocation overlay, long checkedAt) {}

    /** Base texture -> verdict. Tiny: one entry per AM base texture ever drawn while asleep. */
    private static final Map<ResourceLocation, Verdict> VERDICTS = new ConcurrentHashMap<>();

    public AmSleepEyesLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    /** Called from the renderer constructor mixins ({@code layers} is access-transformed public). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void attach(LivingEntityRenderer renderer) {
        renderer.layers.add(new AmSleepEyesLayer(renderer));
    }

    /** True when the eyes of this mob should be drawn closed now (also hides AM's raccoon glow eyes). */
    public static boolean eyesClosed(@Nullable LivingEntity e) {
        return e != null && AmNatSleepClientConfig.animEnabled() && AmNatSleepClientConfig.closedEyes()
                && CacSleepClientCache.isAsleep(e);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T entity, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        try {
            if (entity.isInvisible() || !eyesClosed(entity)) return;
            ResourceLocation overlay = overlayFor(getTextureLocation(entity));
            if (overlay == null) return;
            VertexConsumer vc = buffer.getBuffer(RenderType.entityCutoutNoCull(overlay));
            getParentModel().renderToBuffer(poseStack, vc, packedLight,
                    LivingEntityRenderer.getOverlayCoords(entity, 0.0F), 1.0F, 1.0F, 1.0F, 1.0F);
        } catch (Throwable t) {
            // cosmetic: never break the entity render
        }
    }

    @Nullable
    private static ResourceLocation overlayFor(@Nullable ResourceLocation base) {
        if (base == null) return null;
        long now = System.nanoTime();
        Verdict v = VERDICTS.get(base);
        if (v != null && now - v.checkedAt() < RECHECK_NANOS) {
            return v.overlay();
        }
        ResourceLocation overlay = overlayName(base);
        if (overlay != null) {
            try {
                if (Minecraft.getInstance().getResourceManager().getResource(overlay).isEmpty()) overlay = null;
            } catch (Throwable t) {
                overlay = null;
            }
        }
        VERDICTS.put(base, new Verdict(overlay, now));
        return overlay;
    }

    /**
     * {@code alexsmobs:textures/entity/<rel>.png} -&gt;
     * {@code buildingbridges:textures/entity/am/sleep/<rel, '/' -> '_'>_eyes_closed.png}; null for anything else.
     */
    @Nullable
    static ResourceLocation overlayName(ResourceLocation base) {
        if (!AM_NAMESPACE.equals(base.getNamespace())) return null;
        String path = base.getPath();
        if (!path.startsWith(BASE_PREFIX) || !path.endsWith(BASE_SUFFIX)) return null;
        String name = path.substring(BASE_PREFIX.length(), path.length() - BASE_SUFFIX.length()).replace('/', '_');
        if (name.isEmpty()) return null;
        return new ResourceLocation("buildingbridges", OVERLAY_PREFIX + name + OVERLAY_SUFFIX);
    }
}
