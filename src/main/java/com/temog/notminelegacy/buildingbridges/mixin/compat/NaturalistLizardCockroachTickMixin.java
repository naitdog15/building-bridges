package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Lizard;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderHolder;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} for Lizard's per-tick cockroach-predation bookkeeping —
 * {@code aiStep} is a genuine vanilla override and Mixin's refmap AP does not cover a
 * vanilla-inherited method reached through a third-party class reference (see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). Confirmed via bytecode that Lizard's
 * own {@code aiStep()} unconditionally calls {@code super.aiStep()} (resolving through
 * {@code TamableAnimal} → {@code Animal} → {@code Mob}), so a TAIL inject here still fires every
 * Lizard tick.
 *
 * <p>Split into its own tiny class (rather than folding into
 * {@code NaturalistLizardCockroachPredationMixin}) because that mixin must stay targeted at
 * {@code Lizard} directly for its {@code @Unique} state and its {@code <init>}-based
 * {@code registerGoals} fix — a single {@code @Mixin} class can only have one target. The actual
 * tick logic (and all its state) still lives there, reached here purely through the
 * {@link CockroachSpiderHolder} interface bridge.
 */
@Mixin(Mob.class)
public abstract class NaturalistLizardCockroachTickMixin {

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void bb$tickCockroachPredation(CallbackInfo ci) {
        if (!(((Object) this) instanceof Lizard self)) return;
        ((CockroachSpiderHolder) self).buildingbridges$tickCockroachPredation();
    }
}
