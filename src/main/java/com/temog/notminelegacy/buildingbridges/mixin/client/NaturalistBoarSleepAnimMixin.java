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
 * Plays Building Bridges' own boar sleep clips ({@code bb_sleep_lie_enter -> loop}, {@code exit} on waking; file
 * {@code buildingbridges:animations/entity/nat/boar_sleep.animation.json}) on a boar that BB's sleep goal has put to
 * sleep (wave 2; state from {@code CacSleepClientCache}). Naturalist ships no boar sleep clip.
 *
 * <p>Hook: HEAD of {@code Boar.predicate(AnimationState)} (protected generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap naturalist-5.0pre4; the only controller, {@code "controller"}, transition 10).
 * Naturalist's order is moving (run / walk, speed 2.0 / 1.5) &gt; idle (speed 1.0); a sleeping boar is held still by
 * the goal, so the hook wins while asleep (and during the short exit window) and hands back to Naturalist otherwise.
 *
 * <p>Client only; gated on naturalist by the {@code Naturalist*} name rule of the mixin plugin. {@code require = 0}.
 * Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Boar", remap = false)
public abstract class NaturalistBoarSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.BOAR_BB, self, controller)) return;
            RawAnimation raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.BOAR_BB, self, controller);
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep Naturalist's animation
        }
    }
}
