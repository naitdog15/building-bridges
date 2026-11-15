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
 * Keeps CAC's look-at code off the otter while a Building Bridges sleep clip plays, and applies the client
 * {@code breathingIntensity}.
 *
 * <p>What CAC's {@code OtterModel.setCustomAnimations} does (dev tree OtterModel.java:22-48), after the
 * controllers: on land it zeroes {@code main} X/Y/Z; in water it writes the look pitch (X) and yaw (Y) onto
 * {@code main} unless eating or floating (which tilts the whole floating otter); on land it writes the clamped
 * look yaw onto {@code head}. None of {@code main}/{@code head} is keyed by the sleep clips, so the pose would
 * only be tilted, not destroyed, but the handover asks for a still sleeper.
 *
 * <p>How: HEAD of the javac bridge {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} copies the
 * XYZ rotations of {@code main} and {@code head} (the controller output at that point), TAIL writes them back,
 * only while a {@code bb_sleep_} clip is the controller's clip ({@code native} mode and awake frames stay pure
 * CAC). The bone snapshots GeckoLib keeps for blending were taken before CAC's write, so nothing feeds back.
 * {@code body_2} scale is scaled by {@code breathingIntensity} at TAIL.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.OtterModel", remap = false)
public abstract class CritterOtterModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"main", "head"};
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
