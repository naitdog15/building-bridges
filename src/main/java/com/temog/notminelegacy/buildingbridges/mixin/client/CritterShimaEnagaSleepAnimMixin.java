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
import software.bernie.geckolib.core.object.PlayState;

/**
 * Plays the Building Bridges sleep clip on a sleeping shima enaga.
 *
 * <p>Hook: head of {@code ShimaEnagaEntity.predicate(AnimationState)} (dev tree ShimaEnagaEntity.java:197, controller
 * registered at :221). CAC's order is sit (:200) > on-ground idle > fly. The shima's baseline sleep sets the vanilla
 * sit pose, so the BB branch must come BEFORE :200 (it does: this is the method head) and applies only on the
 * ground (a flying shima is never asleep). There is no native sleep clip, so {@code native} is treated as
 * {@code auto} (BB default).
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.ShimaEnagaEntity", remap = false)
public abstract class CritterShimaEnagaSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!CacSleepAnimations.relevant(self, controller)) return;
            RawAnimation raw = null;
            if (self.onGround()) {
                raw = CacSleepAnimations.pickAndTune("shima_enaga", self, CacSleepAnimations.isBaby(self), false, controller);
            } else {
                CacSleepAnimations.handBack(controller);
            }
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep CAC's animation
        }
    }
}
