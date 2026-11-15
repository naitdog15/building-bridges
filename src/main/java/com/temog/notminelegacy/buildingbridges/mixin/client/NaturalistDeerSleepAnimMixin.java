package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.client.sleep.NatSleepAnimations;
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
 * Plays Naturalist's own (otherwise unused) {@code animation.sf_nba.deer.rest} clip on a deer that Building
 * Bridges' sleep goal has put to sleep (wave B1; state from {@code CacSleepClientCache}).
 *
 * <p>Hook: HEAD of {@code Deer.predicate(AnimationState)} (protected generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap naturalist-5.0pre4; it drives the main {@code "controller"}, transition
 * 5). Naturalist's order is moving (run / walk) &gt; idle; a sleeping deer is held still by the goal, so the hook
 * simply wins while asleep and hands back to Naturalist otherwise. The {@code eat_controller} is untouched.
 *
 * <p>Client only; gated on naturalist by the {@code Naturalist*} name rule of the mixin plugin. {@code require = 0}:
 * a descriptor change in the deployed jar silently disables the pose. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Deer", remap = false)
public abstract class NaturalistDeerSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.DEER, self, controller)) return;
            RawAnimation raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.DEER, self, controller);
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep Naturalist's animation
        }
    }
}
