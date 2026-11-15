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
 * Naturalist {@code BoarModel} side of the wave-2 boar sleep (two jobs, one model):
 *
 * <p><b>1. Animation-resource fallback.</b> Makes {@code bb_sleep_lie_enter|loop|exit} resolvable on the boar model
 * WITHOUT touching Naturalist's animation file. GeckoLib 4.8.2 {@code GeoModel#getAnimation(T, String)} (javap) looks
 * a clip up in {@code getAnimationResource(T)} first and only on a miss walks {@code getAnimationResourceFallbacks(T)}
 * (default: empty array). {@code BoarModel} extends {@code GeoModel<Boar>} directly and does NOT declare that method
 * (javap naturalist-5.0pre4: only getModel/Texture/AnimationResource, setCustomAnimations and their bridges), so this
 * mixin ADDS the override: a plain public method with GeckoLib's erased parameter {@code GeoAnimatable}, merged into
 * the target (same technique as {@code CritterSleepAnimationResourceMixin}). It returns
 * {@code buildingbridges:animations/entity/nat/boar_sleep.animation.json} for an ADULT boar while that file is baked,
 * else the empty array ({@link NatSleepAnimations#bbFallbacksFor}: crash guard). Naturalist's clips are still found
 * first; the {@code bb_sleep_} names never collide with them.
 *
 * <p><b>2. Head-look suppression.</b> {@code BoarModel.setCustomAnimations} (dev tree, same in the jar) writes, after
 * the controllers and every frame, {@code head} scale (1.75 baby / 1.0 adult), rotX = head pitch and rotZ = net head
 * yaw. While a BB boar clip is active on a controller, HEAD of the javac bridge
 * {@code setCustomAnimations(GeoAnimatable, long, AnimationState)} saves the XYZ rotation of {@code head} (the clip
 * output at that point) and TAIL puts it back, so the sleeping head stays in the clip pose. Scale is left alone
 * (adults: 1.0, which the clip is authored at). Every awake frame stays pure Naturalist.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0} on the injections. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.client.model.BoarModel", remap = false)
public abstract class NaturalistBoarModelSleepMixin {

    @Unique private static final String[] BB$BONES = {"head"};
    @Unique private float[] bb$saved;
    @Unique private boolean bb$active;

    /** Merged override of {@code GeoModel#getAnimationResourceFallbacks(GeoAnimatable)} (see class comment). */
    public ResourceLocation[] getAnimationResourceFallbacks(GeoAnimatable animatable) {
        return NatSleepAnimations.bbFallbacksFor(NatSleepAnimations.BOAR_BB, animatable);
    }

    @Inject(method = "setCustomAnimations(Lsoftware/bernie/geckolib/core/animatable/GeoAnimatable;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
            at = @At("HEAD"), remap = false, require = 0)
    private void bb$beginSleepPass(GeoAnimatable animatable, long instanceId, AnimationState<?> state, CallbackInfo ci) {
        if (this.bb$saved == null) this.bb$saved = new float[BB$BONES.length * 3];
        this.bb$active = NatSleepAnimations.beginModelPass(NatSleepAnimations.BOAR_BB, (GeoModel<?>) (Object) this,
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
