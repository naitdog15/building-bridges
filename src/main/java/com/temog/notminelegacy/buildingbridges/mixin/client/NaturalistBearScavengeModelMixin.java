package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * Adult-bear beehive-pawing pose. While the bear is raiding a hive
 * ({@link IBearTameCompanion#buildingbridges$isRaiding()}), it raises its RIGHT PAW up to the
 * hive and presses/scratches forward onto the block in a repeating motion — a clear "pawing at
 * the block" gesture, distinct from the combat swipe (the JSON attack animation driven by the
 * IS_GRABBING flag via {@code attackPredicate}).
 *
 * <p>This is a hand-pose in {@code setCustomAnimations}, mirroring the cub's eat pose in
 * {@link com.temog.notminelegacy.noaddedsugar.client.model.BabyBearModel}. setCustomAnimations
 * runs AFTER the GeckoLib controllers, so directly writing the bone rotation/position wins over
 * whatever locomotion animation the controller posed this frame. Only {@code right_arm} is
 * touched, and only while raiding and not eating — every other state is untouched, so normal
 * idle/walk/sit/eat play unchanged. The HEAD is deliberately left to the look-controller (an
 * added downward head tilt read in-game as the bear snouting the block rather than pawing it).
 *
 * <p>Full method descriptor is used to bind the typed {@code setCustomAnimations(Bear, …)}
 * overload rather than the GeckoLib bridge {@code (GeoAnimatable, …)} method.
 */
@Mixin(targets = "com.starfish_studios.naturalist.client.model.BearModel", remap = false)
public class NaturalistBearScavengeModelMixin {

    @Inject(
        method = "setCustomAnimations(Lcom/starfish_studios/naturalist/common/entity/Bear;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
        at = @At("TAIL"), remap = false
    )
    private void buildingbridges$scavengePose(Bear bear, long instanceId,
            AnimationState<Bear> state, CallbackInfo ci) {
        if (!(bear instanceof IBearTameCompanion tame) || !tame.buildingbridges$isRaiding()) return;
        if (bear.isEating()) return; // an active eat pose takes precedence

        @SuppressWarnings("unchecked")
        GeoModel<Bear> model = (GeoModel<Bear>)(Object) this;
        CoreGeoBone rightArm = model.getAnimationProcessor().getBone("right_arm");
        if (rightArm == null) return;

        final float DEG   = Mth.DEG_TO_RAD;
        // ~1.1 Hz pawing cadence (period ≈ 18 ticks). 0.9f was ~2.9 Hz — too fast to read.
        final float press = Mth.cos(bear.tickCount * 0.35f); // -1 .. 1

        // Raise the right paw forward and UP to the hive, then press onto it. rotX ≈ -90 swings the
        // arm from hanging-down to pointing straight forward (horizontal); the ±25° sweep gives a
        // visible down-press against the block face. PosY lifts the whole arm to hive height;
        // PosZ extends it forward toward the block.
        rightArm.setRotX((-92f + press * 25f) * DEG);
        rightArm.setRotY(-7f * DEG);  // slight inward so the paw centers in front of the snout
        rightArm.setPosY(2.0f);       // lift to hive height
        rightArm.setPosZ(-4.5f);      // reach forward onto the block
    }
}
