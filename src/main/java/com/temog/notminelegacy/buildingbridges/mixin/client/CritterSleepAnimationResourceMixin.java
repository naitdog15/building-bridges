package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepAnimations;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.model.GeoModel;

/**
 * Makes the Building Bridges sleep clips ({@code bb_sleep_<variant>_enter|loop|exit}) resolvable on the
 * Critters and Companions models of the ferret, red panda, otter, shima enaga and snail, WITHOUT touching
 * any CAC animation file.
 *
 * <p>GeckoLib 4.8.2 {@code GeoModel#getAnimation(T, String)} (GeoModel.java:136-160) looks a clip up in
 * {@code getAnimationResource(T)} first and only on a miss walks {@code getAnimationResourceFallbacks(T)}
 * (GeoModel.java:83, default: empty array). CAC's {@code AgingGeoModel} does not override it, so this
 * mixin ADDS the override (a plain public method that Mixin merges into the target; the parameter is the
 * erased {@code GeoAnimatable}, exactly GeoModel's erasure, so it overrides rather than overloads).
 * The result is the {@code buildingbridges:animations/entity/cac/<mob>_sleep.animation.json} file for
 * ADULTS of the five mobs; for BABIES of the five mobs it is
 * {@code buildingbridges:animations/entity/cac/baby_<mob>_sleep.animation.json}, but only while that file is baked
 * and the client config {@code babyClips} is on and Added Sugar's Tiny Takeover pack is registered (see {@link CacSleepAnimations#fallbacksFor}: an unbaked last
 * fallback would make GeckoLib throw); every other CAC mob gets the empty array, which is what the original
 * returns. CAC clips are still found first, so nothing CAC plays can change; the
 * {@code bb_sleep_} names never collide with a CAC clip.
 *
 * <p>The lookup runs inside {@code AnimationController.process} (the model's processor is active), so the
 * same call also runs the one-shot rig audit of {@link CacSleepAnimations#auditRigOnce}.
 *
 * <p>Gated on crittersandcompanions by the {@code Critter*} name rule in BuildingBridgesMixinPlugin.
 * Client only ("client" array of buildingbridges.mixins.json).
 *
 * <p>UNVERIFIED: that CAC jar 2.7.1's {@code AgingGeoModel} (compiled against GeckoLib 4.2.3) does not
 * declare its own {@code getAnimationResourceFallbacks}; the dev tree does not.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.client.model.geo.AgingGeoModel", remap = false)
public abstract class CritterSleepAnimationResourceMixin {

    public ResourceLocation[] getAnimationResourceFallbacks(GeoAnimatable animatable) {
        return CacSleepAnimations.fallbacksFor(animatable, (GeoModel<?>) (Object) this);
    }
}
