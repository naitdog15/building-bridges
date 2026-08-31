package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * References Naturalist's shared bird geometry/animation/texture directly by
 * {@link ResourceLocation} — no asset duplication, same cross-mod-reference technique already
 * used for Aerbunny's Aether textures and the chest-overlay layers.
 *
 * <p>Parameterized over the bare {@link GeoAnimatable} interface (not {@code EntityBlueJay}) so
 * this compiles without raw types: AM's {@code EntityBlueJay} only becomes {@code GeoAnimatable}
 * at class-load time via {@code AMBlueJayBridgeMixin}, not as a compile-time declared interface,
 * so this module can't reference it as a generic type argument directly. Every resource here is
 * a fixed constant (blue jay always uses the bluejay texture — no per-instance branching like
 * Naturalist's own {@code BirdModel} needs for its six subtypes), so the weaker bound costs
 * nothing.
 */
public class BlueJayGeoModel extends GeoModel<GeoAnimatable> {

    private static final ResourceLocation MODEL =
            new ResourceLocation("naturalist", "geo/entity/bird.geo.json");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation("naturalist", "animations/bird.rp_anim.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation("naturalist", "textures/entity/bird/bluejay.png");
    private static final ResourceLocation SHINY_TEXTURE =
            new ResourceLocation("buildingbridges", "textures/entity/blue_jay/blue_jay_shiny_overlay.png");

    /**
     * Flipped by {@link BlueJayGeoRenderer} around its second (shiny-overlay) render pass, so
     * this same model can supply a different texture for that pass without a second class.
     */
    static final ThreadLocal<Boolean> SHINY_PASS = ThreadLocal.withInitial(() -> false);

    @Override
    public ResourceLocation getModelResource(GeoAnimatable animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getAnimationResource(GeoAnimatable animatable) {
        return ANIMATION;
    }

    @Override
    public ResourceLocation getTextureResource(GeoAnimatable animatable) {
        return SHINY_PASS.get() ? SHINY_TEXTURE : TEXTURE;
    }

    /**
     * Procedural alternating leg swing, layered on top of whichever clip the controller picked
     * (always "idle" while grounded — see {@code AMBlueJayBridgeMixin}'s predicate). Naturalist's
     * own shipped "walk" clip is NOT used: its leg keyframes target bones named
     * {@code left_leg}/{@code right_leg}, which don't match {@code bird.geo.json}'s actual bone
     * names ({@code leftLeg}/{@code rightLeg}) — they silently fail to bind, leaving only the
     * clip's whole-body Y-bounce (bone name {@code body} matches) applied, i.e. a hop with
     * stationary legs. This drives the two leg bones directly from the same
     * {@code limbSwing}/{@code limbSwingAmount} values AM's own Citadel model's
     * {@code setupAnim} already consumes, in proper opposite phase (a real walk gait, not a
     * synchronized hop).
     */
    @Override
    public void setCustomAnimations(GeoAnimatable animatable, long instanceId, @Nullable AnimationState<GeoAnimatable> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);
        if (animationState == null || !(animatable instanceof EntityBlueJay jay)) return;
        if (jay.isFlying() || jay.isVehicle()) return;

        float limbSwingAmount = animationState.getLimbSwingAmount();
        if (limbSwingAmount <= 0.01F) return;

        float limbSwing = animationState.getLimbSwing();
        float swing = Mth.cos(limbSwing * 0.6662F) * 1.4F * limbSwingAmount;

        CoreGeoBone leftLeg = this.getAnimationProcessor().getBone("leftLeg");
        CoreGeoBone rightLeg = this.getAnimationProcessor().getBone("rightLeg");
        if (leftLeg != null) leftLeg.setRotX(swing);
        if (rightLeg != null) rightLeg.setRotX(-swing);
    }

    /**
     * {@link BlueJayGeoRenderer}'s constructor needs a {@code GeoModel<T>} matching its own open
     * type parameter, not the fixed {@code GeoModel<GeoAnimatable>} declared above — safe to
     * cast unchecked since every method here only ever touches the {@code GeoAnimatable}-typed
     * surface regardless of what {@code T} actually is at the call site.
     */
    @SuppressWarnings("unchecked")
    static <T extends GeoAnimatable> GeoModel<T> forRenderer() {
        return (GeoModel<T>) new BlueJayGeoModel();
    }
}
