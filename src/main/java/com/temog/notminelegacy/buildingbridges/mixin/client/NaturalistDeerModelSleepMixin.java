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
 * Keeps Naturalist's head-look code off a sleeping deer while {@code deer.rest} plays.
 *
 * <p>What {@code DeerModel.setCustomAnimations} does (dev tree DeerModel.java, same in the 5.0pre4 jar): after the
 * controllers, every frame and with no sleep guard, it writes {@code head} rotX = head pitch and rotY = net head
 * yaw unless the deer is eating. {@code deer.rest} keys {@code head} (rotation 0,0,7.5 + a 1 px drop), so without
 * this the sleeping head would keep following the player.
 *
 * <p>How: HEAD of the javac bridge {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} (present in the
 * jar, javap; the method GeckoLib calls) copies the XYZ rotation of {@code head} (the controller output at that
 * point); TAIL writes it back. Only while the rest clip is active on a controller, so every awake frame stays pure
 * Naturalist. Same technique as {@code CritterFerretModelSleepMixin}.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.DeerModel", remap = false)
public abstract class NaturalistDeerModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.DEER, (GeoModel<?>) (Object) this,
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
