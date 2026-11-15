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
 * Applies the client {@code breathingIntensity} to a sleeping snail (no suppression is needed for it).
 *
 * <p>CAC's {@code SnailModel.setCustomAnimations} (dev tree SnailModel.java:32-40) only writes {@code main}
 * (climbing tilt and height), which the sleep clips never key and which is correct to keep (a snail asleep on a
 * wall must stay on the wall). So this mixin restores no bones; it only scales the scale of the breath bone
 * {@code body} by {@code breathingIntensity} at TAIL of the javac bridge
 * {@code setCustomAnimations(GeoAnimatable, long, AnimationState)}, while a {@code bb_sleep_} clip is the
 * controller's clip.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.SnailModel", remap = false)
public abstract class CritterSnailModelSleepMixin {

    @Unique private static final String[] BB$BONES = {};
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
        CacSleepAnimations.endModelPass((GeoModel<?>) (Object) this, BB$BONES, this.bb$saved, "body");
    }
}
