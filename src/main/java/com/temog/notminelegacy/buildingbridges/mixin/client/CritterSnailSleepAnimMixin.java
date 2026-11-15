package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepAnimations;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;

/**
 * Plays the Building Bridges sleep clip on a sleeping snail.
 *
 * <p>Hook: head of the inner class method {@code SnailEntity$SnailAnimations.getCustomAnimation(AnimationState)}
 * (dev tree SnailEntity.java:444; {@code BugAnimations.handle}, BugAnimations.java:36, calls it first and, when it
 * returns non-null, passes the result to {@code controller.setAnimation} before its own fly/dance/sit/walk logic).
 * CAC's own body is: waking up (:445) returns null, sit (:449) returns {@code sit} (body scale 0, fully in the
 * shell). The BB branch goes before both but defers to {@code isWakingUp()} (private, so read through the public
 * {@code getWakingUpTicks() >= 0}), which keeps the triggered {@code hide}/{@code wake_up} animations and the
 * normal wake-up in CAC's hands. The snail controller never sets a transition length itself, so
 * {@link CacSleepAnimations#pickAndTune} restores CAC's default (4) when the BB clip ends. The snail's baseline
 * sleep sets the vanilla sit pose; {@code native} (or {@code useNativeClips}) leaves CAC's {@code sit}.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.SnailEntity$SnailAnimations", remap = false)
public abstract class CritterSnailSleepAnimMixin {

    @Inject(method = "getCustomAnimation(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/animation/RawAnimation;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> state, CallbackInfoReturnable<RawAnimation> cir) {
        try {
            if (!(state.getAnimatable() instanceof Entity self)) return;
            AnimationController<?> controller = state.getController();
            if (!CacSleepAnimations.relevant(self, controller)) return;
            RawAnimation raw = null;
            if (CacSleepAnimations.intValue(self, "getWakingUpTicks", -1) < 0) {
                raw = CacSleepAnimations.pickAndTune("snail", self, CacSleepAnimations.isBaby(self), false, controller);
            } else {
                CacSleepAnimations.handBack(controller);
            }
            if (raw != null) {
                cir.setReturnValue(raw);
            }
        } catch (Throwable ignored) {
            // keep CAC's animation
        }
    }
}
