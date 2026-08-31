package com.temog.notminelegacy.buildingbridges.mixin.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes the cockroach's built-in player-avoidance goal ({@code EntityCockroach$1},
 * an anonymous {@link AvoidEntityGoal}) ignore crouching players, so you can sneak up
 * on roaches.
 *
 * <p>{@code toAvoid} is inherited from {@link AvoidEntityGoal}, not declared on the
 * anonymous {@code $1} class, so it cannot be {@code @Shadow}'d here (Mixin only resolves
 * fields declared on the target class). Instead it is read by casting to the goal and
 * accessing the field, which an access transformer makes public. The injected method is
 * {@code canUse} (the official name; {@code remap = false} matches the sibling
 * {@code AlexsMobsCockroachGapMixin} convention for this Alex's Mobs class).
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCockroach$1")
public abstract class AlexsMobsCockroachPlayerAvoidMixin {

    @Inject(method = "canUse", at = @At("RETURN"), cancellable = true, remap = false)
    private void buildingbridges$ignoreCrouchingPlayers(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            return;
        }
        LivingEntity toAvoid = ((AvoidEntityGoal<?>) (Object) this).toAvoid;
        if (toAvoid instanceof Player player && player.isShiftKeyDown()) {
            cir.setReturnValue(false);
        }
    }
}
