package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.NatSleepAnimations;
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
 * Plays Naturalist's own {@code animation.sf_nba.lizard.sleep} clip (declared as {@code Lizard.SLEEP} but never
 * played by Naturalist) on a lizard that Building Bridges' sleep goal has put to sleep (wave B1; state from
 * {@code CacSleepClientCache}).
 *
 * <p>Hook: HEAD of {@code Lizard.predicate(AnimationState)} (private generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap naturalist-5.0pre4; main {@code "controller"}, transition 0). Naturalist's
 * order is sitting pose &gt; moving &gt; idle (STOP). The sitting-pose branch is deliberately NOT a guard here: the BB
 * goal itself sets the vanilla sitting pose on a wild sleeping lizard (EcosystemSleepVisualSupport), so while the
 * synced state says asleep the sleep clip replaces the sit clip. Guard = tamed: a tamed lizard never BB-sleeps
 * (the server goal refuses it), so its sit pose always stays Naturalist's ({@code isTame} is synced entity data,
 * unlike {@code isOrderedToSit}).
 *
 * <p>Client only; gated on naturalist by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Lizard", remap = false)
public abstract class NaturalistLizardSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.LIZARD, self, controller)) return;
            RawAnimation raw = null;
            if (!(self instanceof TamableAnimal t && t.isTame())) {
                raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.LIZARD, self, controller);
            } else {
                NatSleepAnimations.handBack(NatSleepAnimations.LIZARD, controller);
            }
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep Naturalist's animation
        }
    }
}
