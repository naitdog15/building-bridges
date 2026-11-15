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
 * Naturalist {@code AlligatorModel} side of the wave-3b/3c alligator sleep (hippo pattern,
 * {@code NaturalistHippoModelSleepMixin}):
 *
 * <p><b>1. Animation-resource fallback</b>: adds the {@code getAnimationResourceFallbacks(GeoAnimatable)} override
 * ({@code AlligatorModel} extends {@code GeoModel<Alligator>} directly and does not declare it, javap
 * naturalist-5.0pre4), returning {@code buildingbridges:animations/entity/nat/alligator_sleep.animation.json} for an
 * ADULT alligator while that file is baked, else the empty array (crash guard, {@link NatSleepAnimations#bbFallbacksFor}).
 *
 * <p><b>2. Head-look suppression</b>: {@code AlligatorModel.setCustomAnimations} writes {@code head} scale (1 / 1.5
 * baby), rotX = head pitch and rotY = net head yaw after the controllers. The BB clips do not key {@code head} (the
 * chin-rest pitch is on its parent {@code headRot}), so while a BB alligator clip is active the {@code head} rotation is
 * set back to its bind pose at TAIL of the javac BRIDGE. The bridge TAIL runs after the typed method's TAIL, i.e. after
 * BB's own {@code NaturalistAlligatorModelAnimationMixin} (swim tuck / bask pose), which also returns early while a BB
 * clip is active.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0} on the injections. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.AlligatorModel", remap = false)
public abstract class NaturalistAlligatorModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    /** Merged override of {@code GeoModel#getAnimationResourceFallbacks(GeoAnimatable)} (see class comment). */
    public ResourceLocation[] getAnimationResourceFallbacks(GeoAnimatable animatable) {
        return NatSleepAnimations.bbFallbacksFor(NatSleepAnimations.ALLIGATOR_BB, animatable);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.ALLIGATOR_BB, (GeoModel<?>) (Object) this,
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
