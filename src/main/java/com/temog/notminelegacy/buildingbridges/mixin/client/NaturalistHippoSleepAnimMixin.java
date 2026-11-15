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
 * Plays Building Bridges' own hippo sleep clips ({@code bb_sleep_lie_enter -> loop}, {@code exit} on waking; file
 * {@code buildingbridges:animations/entity/nat/hippo_sleep.animation.json}) on a hippo that BB's sleep goal has put to
 * sleep (wave 2). Naturalist ships no hippo sleep clip.
 *
 * <p>Hook: HEAD of {@code Hippo.predicate(AnimationState)} (PRIVATE generic, erased descriptor
 * {@code (AnimationState)PlayState}, javap naturalist-5.0pre4; main {@code "controller"}, transition 5). Naturalist's
 * order is moving (land: run / walk; water: swim) &gt; still (water: swim_idle; land: idle), with the speed set to
 * {@code 0.8 + limbSwingAmount} first. The hook comes before all of it, so the same BB clip plays whether the hippo
 * rests on the bank or stands in shallow water (the server goal only lets it rest where Naturalist's SmoothFloatGoal
 * does not float it, i.e. water up to about one block deep). The second controller {@code attackController} (bite on
 * swing) is untouched; a sleeping hippo does not swing.
 *
 * <p>Client only; gated by the {@code Naturalist*} name rule. {@code require = 0}. Never throws.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Hippo", remap = false)
public abstract class NaturalistHippoSleepAnimMixin {

    @Inject(method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$sleepAnimation(AnimationState<?> event, CallbackInfoReturnable<PlayState> cir) {
        try {
            Entity self = (Entity) (Object) this;
            AnimationController<?> controller = event.getController();
            if (!NatSleepAnimations.relevant(NatSleepAnimations.HIPPO_BB, self, controller)) return;
            RawAnimation raw = NatSleepAnimations.pickAndTune(NatSleepAnimations.HIPPO_BB, self, controller);
            if (raw != null) {
                controller.setAnimation(raw);
                cir.setReturnValue(PlayState.CONTINUE);
            }
        } catch (Throwable ignored) {
            // keep Naturalist's animation
        }
    }
}
