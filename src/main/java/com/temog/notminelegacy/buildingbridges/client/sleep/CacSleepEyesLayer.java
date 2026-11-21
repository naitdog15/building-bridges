package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import com.temog.notminelegacy.buildingbridges.config.SleepAnimationClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.object.Color;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The "closed eyes" layer of the Critters and Companions sleep cycle (ferret, otter, shima enaga, red panda).
 * While the mob is asleep it re-renders the model once more with an eyelid overlay texture that is
 * transparent everywhere except the eyelid pixels (same size and UV layout as the base texture).
 *
 * <p><b>Texture lookup.</b> From the mob's CURRENT base texture
 * {@code crittersandcompanions:textures/entity/<name>.png} (CAC's model returns {@code baby_<mob>[_n].png}
 * for a baby) the overlay is
 * {@code buildingbridges:textures/entity/cac/sleep/<name>_eyes_closed.png}, e.g. {@code baby_ferret_1.png}
 * gives {@code baby_ferret_1_eyes_closed.png}. Baby overlay files ship for ferret (both variants), otter, red panda
 * and shima enaga; the snail has none. Baby overlays are drawn only while Added Sugar's Tiny Takeover baby pack is
 * registered (they are authored for its rigs). A baby whose overlay file is missing silently gets no eyelids.
 *
 * <p><b>Red panda.</b> An ADULT red panda swaps to CAC's native {@code red_panda_sleeping.png} while its
 * sleeping flag is set; a texture whose name ends in {@code _sleeping} already has closed eyes and is never
 * overlaid ({@link #overlayName}), so an adult red panda is never double-drawn. A BABY red panda has no
 * native sleeping texture (CAC's {@code RedPandaModel} guards the swap with {@code !isBaby()}), so it keeps
 * {@code baby_red_panda.png} and uses {@code baby_red_panda_eyes_closed.png} once that file exists.
 * Snail (eyestalks retract by bone scale) gets no layer.
 *
 * <p><b>Absent overlays.</b> Existence is checked through the {@code ResourceManager} and cached per
 * base texture. A verdict is dropped when the GeckoLib baked-animation map instance changes (a new map is
 * created by every resource reload, same trick as {@code CacSleepAnimations.clipsAvailable}) and in any
 * case after {@link #RECHECK_NANOS}, so a texture added by a resource pack becomes visible without a
 * restart. No entity is retained.
 *
 * <p><b>Render type.</b> {@code RenderType.entityCutoutNoCull}: the same type GeckoLib's
 * {@code GeoModel#getRenderType} uses for the base pass (GeoModel.java:98), so the lids use identical
 * cull/depth state and the coplanar lid faces win the LEQUAL depth test; the overlay is non-emissive,
 * so (unlike {@code AutoGlowingGeoLayer}) it keeps the base pass' packed light and overlay.
 *
 * <p><b>Naturalist (wave B1: deer, lizard).</b> The same layer, attached with {@link #attachNat} by
 * {@code mixin/client/Naturalist*RendererSleepEyesMixin}. Naturalist textures live in sub folders, so the
 * relative path under {@code textures/entity/} is flattened with {@code _}:
 * {@code naturalist:textures/entity/<rel>.png} -&gt;
 * {@code buildingbridges:textures/entity/nat/sleep/<rel with '/' replaced by '_'>_eyes_closed.png}, e.g.
 * {@code deer.png} -&gt; {@code deer_eyes_closed.png}, {@code lizard/green.png} -&gt; {@code lizard_green_eyes_closed.png}.
 * A Naturalist layer reads its switches from {@link AmNatSleepClientConfig} (the CAC file and its knobs are
 * untouched) and only the synced BB asleep state ({@link CacSleepClientCache}) counts. A missing overlay file
 * simply draws nothing, exactly as for CAC.
 *
 * <p>Client only; referenced just from {@code mixin/client/Critter*SleepEyesMixin} and
 * {@code mixin/client/Naturalist*RendererSleepEyesMixin}.
 */
@OnlyIn(Dist.CLIENT)
public class CacSleepEyesLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {

    private static final String CAC_NAMESPACE = "crittersandcompanions";
    private static final String NAT_NAMESPACE = "naturalist";
    private static final String NAT_OVERLAY_PREFIX = "textures/entity/nat/sleep/";
    private static final String BASE_PREFIX = "textures/entity/";
    private static final String BASE_SUFFIX = ".png";
    private static final String OVERLAY_PREFIX = "textures/entity/cac/sleep/";
    private static final String OVERLAY_SUFFIX = "_eyes_closed.png";
    /** Name suffix of CAC's own closed-eyes textures (red_panda_sleeping). */
    private static final String NATIVE_SLEEP_SUFFIX = "_sleeping";
    /** A verdict is re-made at the latest after this long (also covers resource-pack changes that keep the baked map). */
    private static final long RECHECK_NANOS = 5_000_000_000L;

    private static final class Verdict {
        /** The overlay texture, or null when the base texture has no overlay name or the file does not exist. */
        @Nullable
        final ResourceLocation overlay;
        final WeakReference<Object> bakedMap;
        final long checkedAt;

        Verdict(@Nullable ResourceLocation overlay, Object bakedMap, long checkedAt) {
            this.overlay = overlay;
            this.bakedMap = new WeakReference<>(bakedMap);
            this.checkedAt = checkedAt;
        }
    }

    /** Base texture -> verdict. Tiny: one entry per CAC base texture ever drawn while asleep. */
    private static final Map<ResourceLocation, Verdict> VERDICTS = new ConcurrentHashMap<>();

    /** True for the ferret: it also counts as asleep when CAC's own sleeping flag is set. */
    private final boolean checkNativeSleepFlag;
    /** True for a Naturalist renderer (wave B1): switches from {@link AmNatSleepClientConfig}. */
    private final boolean naturalistSleeper;

    public CacSleepEyesLayer(GeoRenderer<T> renderer, boolean checkNativeSleepFlag) {
        this(renderer, checkNativeSleepFlag, false);
    }

    private CacSleepEyesLayer(GeoRenderer<T> renderer, boolean checkNativeSleepFlag, boolean naturalistSleeper) {
        super(renderer);
        this.checkNativeSleepFlag = checkNativeSleepFlag;
        this.naturalistSleeper = naturalistSleeper;
    }

    /** Called from the renderer mixins (their renderer is a wildcard; this captures the type). */
    public static <T extends Entity & GeoAnimatable> void attach(GeoEntityRenderer<T> renderer, boolean checkNativeSleepFlag) {
        renderer.addRenderLayer(new CacSleepEyesLayer<>(renderer, checkNativeSleepFlag));
    }

    /** Naturalist renderers (deer, lizard): synced BB asleep state only, {@link AmNatSleepClientConfig} switches. */
    public static <T extends Entity & GeoAnimatable> void attachNat(GeoEntityRenderer<T> renderer) {
        renderer.addRenderLayer(new CacSleepEyesLayer<>(renderer, false, true));
    }

    @Override
    public void render(PoseStack poseStack, T animatable, BakedGeoModel bakedModel, RenderType renderType,
                       MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick,
                       int packedLight, int packedOverlay) {
        try {
            if (!shouldDraw(animatable)) return;
            ResourceLocation base = getTextureResource(animatable);
            // A CAC layer never maps a Naturalist texture and vice versa (CAC: same result as before, no overlay).
            if (base == null || naturalistSleeper != NAT_NAMESPACE.equals(base.getNamespace())) return;
            ResourceLocation overlay = overlayFor(base);
            if (overlay == null) return;

            RenderType overlayType = RenderType.entityCutoutNoCull(overlay);
            VertexConsumer overlayBuffer = bufferSource.getBuffer(overlayType);
            Color color = getRenderer().getRenderColor(animatable, partialTick, packedLight);
            getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, overlayType, overlayBuffer,
                    partialTick, packedLight, packedOverlay,
                    color.getRedFloat(), color.getGreenFloat(), color.getBlueFloat(), color.getAlphaFloat());
        } catch (Throwable t) {
            // cosmetic: never break the entity render
        }
    }

    private boolean shouldDraw(T animatable) {
        if (naturalistSleeper) {
            return AmNatSleepClientConfig.animEnabled() && AmNatSleepClientConfig.closedEyes()
                    && CacSleepClientCache.isAsleep(animatable);
        }
        if (!SleepAnimationClientConfig.animEnabled() || !SleepAnimationClientConfig.closedEyes()) return false;
        // Baby eyelids are authored for Added Sugar's Tiny Takeover baby rigs (CAC's own baby UVs differ), so a baby
        // only gets them while that pack is registered.
        if (animatable instanceof LivingEntity baby && baby.isBaby()
                && !com.temog.notminelegacy.buildingbridges.compat.AddedSugarBabyPacks.isRegistered("cac_tiny_takeover")) return false;
        if (CacSleepClientCache.isAsleep(animatable)) return true;
        // CAC's own sleeping flag (tamed owner-bed sleep). Read through LivingEntity#isSleeping, which the CAC
        // entity overrides: a by-name reflection lookup would miss the obfuscated name in a production jar.
        return checkNativeSleepFlag && animatable instanceof LivingEntity living && living.isSleeping();
    }

    /** The existing overlay texture for a base texture, or null (cached, see class comment). */
    @Nullable
    private static ResourceLocation overlayFor(@Nullable ResourceLocation base) {
        if (base == null) return null;
        Object baked = GeckoLibCache.getBakedAnimations();
        long now = System.nanoTime();
        Verdict v = VERDICTS.get(base);
        if (v != null && v.bakedMap.get() == baked && now - v.checkedAt < RECHECK_NANOS) {
            return v.overlay;
        }
        ResourceLocation overlay = overlayName(base);
        if (overlay != null) {
            try {
                if (Minecraft.getInstance().getResourceManager().getResource(overlay).isEmpty()) overlay = null;
            } catch (Throwable t) {
                overlay = null;
            }
        }
        VERDICTS.put(base, new Verdict(overlay, baked, now));
        return overlay;
    }

    /** {@code crittersandcompanions:textures/entity/<name>.png} -> {@code buildingbridges:textures/entity/cac/sleep/<name>_eyes_closed.png}. */
    @Nullable
    private static ResourceLocation overlayName(ResourceLocation base) {
        if (NAT_NAMESPACE.equals(base.getNamespace())) return natOverlayName(base);
        if (!CAC_NAMESPACE.equals(base.getNamespace())) return null;
        String path = base.getPath();
        if (!path.startsWith(BASE_PREFIX) || !path.endsWith(BASE_SUFFIX)) return null;
        String name = path.substring(BASE_PREFIX.length(), path.length() - BASE_SUFFIX.length());
        if (name.isEmpty()) return null;
        // A native "_sleeping" texture (adult red panda) already shows closed eyes: never overlay it.
        if (name.endsWith(NATIVE_SLEEP_SUFFIX)) return null;
        return new ResourceLocation("buildingbridges", OVERLAY_PREFIX + name + OVERLAY_SUFFIX);
    }

    /**
     * {@code naturalist:textures/entity/<rel>.png} -&gt;
     * {@code buildingbridges:textures/entity/nat/sleep/<rel, '/' -> '_'>_eyes_closed.png}.
     */
    @Nullable
    private static ResourceLocation natOverlayName(ResourceLocation base) {
        String path = base.getPath();
        if (!path.startsWith(BASE_PREFIX) || !path.endsWith(BASE_SUFFIX)) return null;
        String name = path.substring(BASE_PREFIX.length(), path.length() - BASE_SUFFIX.length()).replace('/', '_');
        if (name.isEmpty()) return null;
        return new ResourceLocation("buildingbridges", NAT_OVERLAY_PREFIX + name + OVERLAY_SUFFIX);
    }
}
