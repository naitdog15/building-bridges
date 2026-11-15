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
 * Keeps Naturalist's head-look code off a sleeping duck while {@code duck.sit} plays (wave 2).
 *
 * <p>{@code DuckModel.setCustomAnimations} (dev tree, same in the 5.0pre4 jar) writes {@code head} scale, rotX = head
 * pitch and rotY = net head yaw after the controllers, every frame. {@code duck.sit} does not key {@code head} (it keys
 * {@code root}, {@code left_leg}, {@code right_leg}), so at TAIL of the javac bridge
 * {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} the {@code head} rotation is set back to its bind pose
 * ({@code getInitialSnapshot}): the sleeping duck holds its head level instead of tracking the player. Only while the sit
 * clip is active on a controller (the HEAD pass decides). Not a HEAD save and restore as for the deer, because GeckoLib
 * 4.8.2 marks a bone changed on {@code setRotX} (javap), so an unkeyed head may keep the old look angle.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.DuckModel", remap = false)
public abstract class NaturalistDuckModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.DUCK, (GeoModel<?>) (Object) this,
                animatable, instanceId, BB$BONES, this.bb$saved);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$endSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (!this.bb$active) return;
        this.bb$active = false;
        // the clip does not key head: hold it at the bind pose (see NatSleepAnimations.endModelPassToRest)
        NatSleepAnimations.endModelPassToRest((GeoModel<?>) (Object) this, BB$BONES);
    }
}
