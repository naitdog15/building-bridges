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
 * Keeps CAC's head-look code off the ferret while a Building Bridges sleep clip plays, and applies the
 * client {@code breathingIntensity}.
 *
 * <p>What CAC's {@code FerretModel.setCustomAnimations} does (dev tree FerretModel.java:26-28), after the
 * controllers and with no sleep guard: it sets {@code head_rotation} X to {@code min(20, pitch)} and Z to
 * {@code -0.5 * yaw} every frame, and sets {@code head} X to {@code pitch - 30} when {@code pitch > 20} and the
 * ferret is not moving. {@code head_rotation} is never keyed by the sleep clips and {@code head} is keyed (the
 * curl lays the neck and head along the flank), so the second write would destroy the pose.
 *
 * <p>How: HEAD of the javac bridge {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} (the method
 * GeckoLib's {@code handleAnimations} calls; same bridge trick as {@code CritterSnailTextureMixin}) copies the
 * XYZ rotations of those two bones, which at that point hold the controller output; TAIL writes them back. Only
 * while a {@code bb_sleep_} clip is the controller's clip, so {@code native} mode and every awake frame stay pure
 * CAC. The bone snapshots GeckoLib keeps for blending were taken before CAC's write, so nothing feeds back.
 * The breath bone ({@code body_2}) scale is scaled by {@code breathingIntensity} at TAIL.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}: if the bridge does not exist in
 * the deployed jar the feature just does nothing. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.FerretModel", remap = false)
public abstract class CritterFerretModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head_rotation", "head"};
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
