package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.mojang.logging.LogUtils;
import com.starfish_studios.naturalist.common.entity.Vulture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes Naturalist's {@code VultureModel} load BuildingBridges' complete vulture animation
 * resource and validates the eight-bone contract used by the corpse-feeding clips.
 *
 * <p><b>Why redirect the whole resource.</b> Naturalist's entity-side {@code predicate()} has the
 * upstream clip name {@code animation.sf_nba.vulture.fly} hardcoded into its sole controller, so
 * pointing the model at a partial animation file would make ordinary flight fail before any
 * corpse behaviour was involved. The BuildingBridges resource therefore carries every upstream
 * clip name verbatim, including that native fly clip, as well as the four corpse-state clips.
 * Returning {@code buildingbridges:animations/vulture_corpse.rp_anim.json} directly is deliberate:
 * it keeps ownership explicit and does not rely on unspecified resource-pack ordering between
 * the Naturalist and BuildingBridges jars to shadow {@code naturalist:animations/vulture.rp_anim.json}.
 *
 * <p><b>Naturalist version-drift mitigation.</b> The verified source rig is from Naturalist
 * 5.0pre4 while the runtime dependency is 5.0pre5. GeckoLib silently ignores an animation channel
 * whose bone name no longer resolves, which would otherwise turn a pre5 rig rename into an
 * invisible no-op. On the first custom-animation pass, after GeckoLib has installed the baked
 * model into the animation processor, this mixin probes every bone used by the new clips. Missing
 * names produce a one-shot warning. The warned-name set is static and concurrent so repeated
 * render frames, renderer instances, or resource-driven model instances cannot spam the log.
 */
@Mixin(targets = "com.starfish_studios.naturalist.client.model.VultureModel", remap = false)
public abstract class NaturalistVultureAnimationResourceMixin {

    @Unique
    private static final Logger buildingbridges$LOGGER = LogUtils.getLogger();

    /** Exact rig contract shared by the land, perched, feed, and takeoff clips. */
    @Unique
    private static final String[] buildingbridges$CORPSE_ANIMATION_BONES = {
        "body",
        "tail",
        "head",
        "held_item",
        "right_wing",
        "right_wing_tip",
        "left_wing",
        "left_wing_tip"
    };

    /** Bone names already reported missing; membership makes each warning process-wide one-shot. */
    @Unique
    private static final Set<String> buildingbridges$WARNED_MISSING_BONES =
            ConcurrentHashMap.newKeySet();

    /** The processor belongs to this model instance, so each instance receives one complete audit. */
    @Unique
    private boolean buildingbridges$checkedCorpseAnimationBones;

    /**
     * Replaces Naturalist's animation-resource location with the complete BuildingBridges-owned
     * file. The full descriptor intentionally excludes GeckoLib's compiler-generated
     * {@code GeoAnimatable} bridge overload from this injection target.
     */
    @Inject(
        method = "getAnimationResource(Lcom/starfish_studios/naturalist/common/entity/Vulture;)Lnet/minecraft/resources/ResourceLocation;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    @SuppressWarnings("removal")
    private void buildingbridges$useCorpseAnimationResource(
            Vulture vulture,
            CallbackInfoReturnable<ResourceLocation> cir) {
        cir.setReturnValue(new ResourceLocation(
                "buildingbridges",
                "animations/vulture_corpse.rp_anim.json"));
    }

    /**
     * Runs the rig audit at the earliest reliable point: GeckoLib's renderer resolves the baked
     * model and calls {@code AnimationProcessor#setActiveModel} before it dispatches
     * {@code setCustomAnimations}. Performing this check from {@code getAnimationResource} would
     * be too early because that lookup can happen while the processor has no registered bones.
     */
    @Inject(
        method = "setCustomAnimations(Lcom/starfish_studios/naturalist/common/entity/Vulture;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
        at = @At("HEAD"),
        remap = false
    )
    private void buildingbridges$validateCorpseAnimationBones(
            Vulture entity,
            long instanceId,
            AnimationState<Vulture> animationState,
            CallbackInfo ci) {
        if (this.buildingbridges$checkedCorpseAnimationBones) {
            return;
        }

        this.buildingbridges$checkedCorpseAnimationBones = true;

        // The merged target extends GeoModel<Vulture>; the cast exposes its inherited processor
        // to javac without shadowing an inherited method, matching the established alligator mixin.
        @SuppressWarnings("unchecked")
        GeoModel<Vulture> model = (GeoModel<Vulture>) (Object) this;

        for (String boneName : buildingbridges$CORPSE_ANIMATION_BONES) {
            buildingbridges$warnOnceIfBoneMissing(model, boneName);
        }
    }

    /**
     * Converts GeckoLib's silent unknown-bone behaviour into a visible compatibility warning.
     * The null check is intentionally against {@code getAnimationProcessor().getBone(name)}
     * itself, which is the same lookup GeckoLib uses when binding animation channels.
     */
    @Unique
    private static void buildingbridges$warnOnceIfBoneMissing(
            GeoModel<Vulture> model,
            String boneName) {
        if (model.getAnimationProcessor().getBone(boneName) == null
                && buildingbridges$WARNED_MISSING_BONES.add(boneName)) {
            buildingbridges$LOGGER.warn(
                    "[BuildingBridges] Naturalist vulture animation bone '{}' did not resolve in the runtime rig; "
                            + "corpse animation channels targeting it will be ignored (reference 5.0pre4, runtime 5.0pre5)",
                    boneName);
        }
    }
}
