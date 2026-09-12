package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Snake;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderHolder;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dispatch mixin onto vanilla {@code Mob} for Snake's per-tick "step on a snake, get bitten"
 * reflex and cockroach-predation bookkeeping — both formerly separate {@code aiStep} TAIL injects
 * on the string-targeted {@code Snake} class, which fails at runtime (Mixin's refmap AP doesn't
 * cover a vanilla-inherited method reached through a third-party class reference; see
 * {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). Confirmed via bytecode that Snake's
 * own {@code aiStep()} unconditionally calls {@code super.aiStep()} (resolving through the
 * empty {@code ClimbingAnimal}/{@code NaturalistAnimal} to {@code Animal}, which itself
 * unconditionally calls further up to {@code Mob.aiStep()}), so a TAIL inject here still fires
 * every Snake tick.
 *
 * <p>Both original injects' logic (heavily dependent on {@code NaturalistSnakeCockroachPredationMixin}'s
 * own {@code @Unique} state) now live there, reached through the {@link CockroachSpiderHolder}
 * bridge method.
 */
@Mixin(Mob.class)
public abstract class NaturalistSnakeTickMixin {

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void bb$tickSnake(CallbackInfo ci) {
        if (!(((Object) this) instanceof Snake self)) return;
        ((CockroachSpiderHolder) self).buildingbridges$tickCockroachPredation();
    }
}
