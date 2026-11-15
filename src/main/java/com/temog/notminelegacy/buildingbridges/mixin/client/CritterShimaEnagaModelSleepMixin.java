package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepAnimations;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * Keeps CAC's head-look code off the shima enaga while a Building Bridges sleep clip plays, and applies the
 * client {@code breathingIntensity}.
 *
 * <p>What CAC's {@code ShimaEnagaModel.setCustomAnimations} does (dev tree ShimaEnagaModel.java:23-24), after
 * the controllers and with no guard: it sets {@code head_rotation} X to {@code (pitch + 10) * 0.6} and Y to
 * {@code yaw * 0.6} every frame. The sleep clips key {@code head_animation} (the parent), not
 * {@code head_rotation}, so the look-at would only add an offset on top of the tucked head.
 *
 * <p>How: HEAD of the javac bridge {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} copies the
 * XYZ rotations of {@code head_rotation} (the controller output), TAIL writes them back, only while a
 * {@code bb_sleep_} clip is the controller's clip. {@code main} scale is scaled by {@code breathingIntensity} at
 * TAIL.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.ShimaEnagaModel", remap = false)
public abstract class CritterShimaEnagaModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head_rotation"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = CacSleepAnimations.beginModelPass((GeoModel<?>) (Object) this, animatable, instanceId, BB$BONES, this.bb$saved);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$endSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (!this.bb$active) return;
        this.bb$active = false;
        CacSleepAnimations.endModelPass((GeoModel<?>) (Object) this, BB$BONES, this.bb$saved, "main");
    }
}
