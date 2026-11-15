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
 * Plays the Building Bridges sleep clip on a sleeping otter.
 *
 * <p>Hook: head of {@code OtterEntity.animation(AnimationState)} (dev tree OtterEntity.java:424; called by
 * {@code predicate} at :452, which passes the result to {@code controller.setAnimation}). CAC's order is floating
 * ({@code swim_2}, :425) > eating (:429) > in water (:439) > moving > idle. The BB branch comes first but skips
 * floating and eating: FLOATING is CAC's eat-on-back state (its {@code aiStep} runs a float timer, :190-197) and
 * must never be set for sleep, and an eating otter is by definition awake. The second controller
 * {@code floating_hands_controller} only plays while floating and eating, so it is unaffected.
 *
 * <p>The otter controller never sets a transition length itself, so {@link CacSleepAnimations#pickAndTune}
 * restores CAC's default (4) the first frame a BB clip stops being chosen. Variant: {@code auto} is
 * {@code float} in water and {@code curl} on land; a forced {@code float} on land becomes {@code belly_up}.
 * The otter has no native sleep clip, so {@code native} is treated as {@code auto} (BB default).
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.OtterEntity", remap = false)
public abstract class CritterOtterSleepAnimMixin {

    @Inject(method = "animation(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/animation/RawAnimation;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<RawAnimation> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!CacSleepAnimations.relevant(self, controller)) return;
            RawAnimation raw = null;
            if (!CacSleepAnimations.flag(self, "isFloating") && !CacSleepAnimations.flag(self, "isEating")) {
                raw = CacSleepAnimations.pickAndTune("otter", self, CacSleepAnimations.isBaby(self), self.isInWater(), controller);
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
