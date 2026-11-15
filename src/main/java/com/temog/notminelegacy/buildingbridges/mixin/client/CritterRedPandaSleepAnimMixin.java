package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepAnimations;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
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
 * Plays the Building Bridges sleep clip on a sleeping red panda.
 *
 * <p>Hook: head of {@code RedPandaEntity.predicate(AnimationState)} (dev tree RedPandaEntity.java:192, controller
 * registered at :231). CAC's order is alert (:195, {@code angry}) > sit (:198) > native sleep (:201) > water >
 * moving > idle. BB wins over the native sleep branch but never over an alert panda or a sit pose, so the guards
 * leave those to CAC. The BB adapter sets the native sleeping flag, which also gives the {@code _sleeping}
 * texture and keeps CAC's head-look code off the head bones (the model mixin restores them as well, so the pose
 * does not depend on that flag alone). In {@code native} mode {@link CacSleepAnimations#pickAndTune} returns null
 * and CAC's own {@code sleep} clip plays.
 *
 * <p>Client only; gated by the {@code Critter*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.RedPandaEntity", remap = false)
public abstract class CritterRedPandaSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!CacSleepAnimations.relevant(self, controller)) return;
            RawAnimation raw = null;
            if (!CacSleepAnimations.flag(self, "isAlert")
                    && !(self instanceof TamableAnimal t && t.isInSittingPose())) {
                raw = CacSleepAnimations.pickAndTune("red_panda", self, CacSleepAnimations.isBaby(self), false, controller);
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
