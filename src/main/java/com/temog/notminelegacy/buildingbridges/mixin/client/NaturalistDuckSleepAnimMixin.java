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
 * Plays Naturalist's own {@code animation.sf_nba.duck.sit} clip (in {@code duck.rp_anim.json}, never played by
 * Naturalist: Duck's RawAnimations are idle, walk, swim and flap only, javap) on a duck that Building Bridges' sleep
 * goal has put to sleep (wave 2; B1 native-clip path).
 *
 * <p>Hook: HEAD of {@code Duck.predicate(AnimationState)} (protected generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap naturalist-5.0pre4; main {@code "controller"}, transition 5). Naturalist's
 * order is in water (swim) &gt; moving (walk) &gt; idle. Guard = in water: the duck sleeps on land only (the server goal
 * is {@code water_mode land}: Duck's FloatGoal at priority 0 shares the JUMP flag and would pre-empt a floating nap
 * every tick; and {@code duck.sit} drops the root 5 px against swim's 3 px, so it would sink the floating body). A duck
 * that ends up in water is woken by the server; until the packet lands the hook hands back to Naturalist's swim clip.
 * The {@code flapController} (airborne only) is untouched.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Duck", remap = false)
public abstract class NaturalistDuckSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.DUCK, self, controller)) return;
            RawAnimation raw = null;
            if (!self.isInWater()) {
                raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.DUCK, self, controller);
            } else {
                NatSleepAnimations.handBack(NatSleepAnimations.DUCK, controller);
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
