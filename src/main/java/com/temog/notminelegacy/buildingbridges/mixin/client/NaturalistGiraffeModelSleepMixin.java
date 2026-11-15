package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.NatSleepAnimations;
import net.minecraft.resources.ResourceLocation;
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
 * Naturalist {@code GiraffeModel} side of the wave-3d giraffe sleep (alligator/hippo pattern for the fallback, deer
 * pattern for the head):
 *
 * <p><b>1. Animation-resource fallback</b>: adds the {@code getAnimationResourceFallbacks(GeoAnimatable)} override
 * ({@code GiraffeModel} extends {@code GeoModel<Giraffe>} directly and does not declare it, javap naturalist-5.0pre4),
 * returning {@code buildingbridges:animations/entity/nat/giraffe_sleep.animation.json} for an ADULT giraffe while that
 * file is baked, else the empty array (crash guard, {@link NatSleepAnimations#bbFallbacksFor}).
 *
 * <p><b>2. Head-look suppression</b>: {@code GiraffeModel.setCustomAnimations} writes {@code head} scale (1 / 1.3
 * calf), rotX = head pitch and rotY = net head yaw after the controllers. On the giraffe {@code head} is the whole upper
 * neck column, so the BB clips DO key {@code head} rotation (the neck laid back along the body). HEAD of the javac
 * BRIDGE copies the controller output of {@code head}; TAIL writes it back (same technique as
 * {@code NaturalistDeerModelSleepMixin}). Only while a BB giraffe clip is active on a controller; every awake frame
 * stays pure Naturalist. Scale is never touched (adults: Naturalist writes 1).
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0} on the injections. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.GiraffeModel", remap = false)
public abstract class NaturalistGiraffeModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    /** Merged override of {@code GeoModel#getAnimationResourceFallbacks(GeoAnimatable)} (see class comment). */
    public ResourceLocation[] getAnimationResourceFallbacks(GeoAnimatable animatable) {
        return NatSleepAnimations.bbFallbacksFor(NatSleepAnimations.GIRAFFE_BB, animatable);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.GIRAFFE_BB, (GeoModel<?>) (Object) this,
                animatable, instanceId, BB$BONES, this.bb$saved);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$endSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (!this.bb$active) return;
        this.bb$active = false;
        // the clip keys head: put back the controller output Naturalist's look-at overwrote
        NatSleepAnimations.endModelPass((GeoModel<?>) (Object) this, BB$BONES, this.bb$saved);
    }
}
