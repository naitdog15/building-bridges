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
 * Keeps CAC's head-look code off the red panda while a Building Bridges sleep clip plays, and applies the
 * client {@code breathingIntensity}.
 *
 * <p>What CAC's {@code RedPandaModel.setCustomAnimations} does (dev tree RedPandaModel.java:29-51): unless the
 * panda is natively {@code isSleeping()}, it rewrites {@code head_axis_align}, {@code head} and
 * {@code head_rotation} to keep the head world-aligned and looking at the target. The BB adapter sets the native
 * sleeping flag, so normally this guard already protects the pose; this mixin makes the pose independent of that
 * flag (the three bones are put back to the controller output while a {@code bb_sleep_} clip plays), which also
 * covers a flag that is momentarily out of sync with the client sleep state.
 *
 * <p>How: HEAD of the javac bridge {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} copies the
 * XYZ rotations of those bones (the controller output), TAIL writes them back, only while a {@code bb_sleep_}
 * clip is the controller's clip. {@code body_2} scale is scaled by {@code breathingIntensity} at TAIL.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.RedPandaModel", remap = false)
public abstract class CritterRedPandaModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head_axis_align", "head", "head_rotation"};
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
        CacSleepAnimations.endModelPass((GeoModel<?>) (Object) this, BB$BONES, this.bb$saved, "body_2");
    }
}
