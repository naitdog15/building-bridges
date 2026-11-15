package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.NatSleepAnimations;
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
 * Keeps Naturalist's head-look code off a sleeping lizard while {@code lizard.sleep} plays.
 *
 * <p>What {@code LizardModel.setCustomAnimations} does (dev tree LizardModel.java, same in the 5.0pre4 jar): after
 * the controllers, every frame, it writes {@code head} rotX = head pitch and rotY = net head yaw (and hides the
 * {@code tail} bone without a tail, which is left alone). {@code lizard.sleep} keys {@code head} (rotation 0,30,0:
 * the head laid to one side), which the yaw write would undo.
 *
 * <p>How: same bridge HEAD/TAIL save-restore as {@link NaturalistDeerModelSleepMixin}, only while the sleep clip
 * is active. Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.LizardModel", remap = false)
public abstract class NaturalistLizardModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.LIZARD, (GeoModel<?>) (Object) this,
                animatable, instanceId, BB$BONES, this.bb$saved);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$endSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (!this.bb$active) return;
        this.bb$active = false;
        NatSleepAnimations.endModelPass((GeoModel<?>) (Object) this, BB$BONES, this.bb$saved);
    }
}
