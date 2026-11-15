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
 * Plays Building Bridges' own giraffe sleep clips ({@code bb_sleep_lie_enter -> loop}, {@code exit} on waking; file
 * {@code buildingbridges:animations/entity/nat/giraffe_sleep.animation.json}) on a giraffe that BB's sleep goal has put
 * to sleep (wave 3d). Naturalist ships no giraffe sleep clip.
 *
 * <p>Hook: HEAD of {@code Giraffe.predicate(AnimationState)} (PRIVATE generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap -s naturalist-5.0pre4; the only controller is {@code "controller"},
 * transition 4). Naturalist's order is moving (run when sprinting or ridden, else walk) &gt; still (idle); the hook comes
 * before all of it and before its {@code setControllerSpeed} (1.0 + limb swing); {@code pickAndTune} puts the
 * controller back to speed 1 for the sleep clips.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Giraffe", remap = false)
public abstract class NaturalistGiraffeSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.GIRAFFE_BB, self, controller)) return;
            RawAnimation raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.GIRAFFE_BB, self, controller);
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep Naturalist's animation
        }
    }
}
