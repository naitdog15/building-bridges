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
 * Plays the Building Bridges sleep clip on a sleeping ferret.
 *
 * <p>Hook: head of {@code FerretEntity.predicate(AnimationState)} (dev tree FerretEntity.java:334, the
 * controller is registered at :366). CAC's order is dig (:337) > sit (:340) > native sleep (:343) > water
 * > moving > idle. BB wins over the native sleep branch but never over digging, a sit pose or water, so
 * the guards below leave those to CAC. Native sleeping flag set by the BB adapter keeps working for the
 * texture and for {@code native} mode (then {@link CacSleepAnimations#pickAndTune} returns null and CAC's
 * own {@code sleep} clip plays).
 *
 * <p>Client only; gated on crittersandcompanions by the {@code Critter*} name rule. {@code require = 0}: a
 * descriptor mismatch in the deployed CAC jar silently disables the feature. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.FerretEntity", remap = false)
public abstract class CritterFerretSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!CacSleepAnimations.relevant(self, controller)) return;
            RawAnimation raw = null;
            if (!CacSleepAnimations.flag(self, "isDigging")
                    && !(self instanceof TamableAnimal t && t.isInSittingPose())
                    && !self.isInWater()) {
                raw = CacSleepAnimations.pickAndTune("ferret", self, CacSleepAnimations.isBaby(self), false, controller);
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
