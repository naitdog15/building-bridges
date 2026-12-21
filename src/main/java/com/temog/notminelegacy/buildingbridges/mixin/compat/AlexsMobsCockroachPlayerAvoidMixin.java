package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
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
 * accessing the field, which an access transformer makes public.
 *
 * <p>The injected method is {@code canUse}'s real SRG name, {@code m_8036_} — the anonymous
 * goal's compiled {@code canUse()} override ships under that name even in the "deobfuscated"
 * dev jar (confirmed via javap against run/mods_raw/alexsmobs-*.jar), so the literal name
 * "canUse" does not exist in the compiled class and fails to bind. {@code remap = false} keeps
 * this a literal bytecode-name reference rather than a refmap lookup.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCockroach$1")
public abstract class AlexsMobsCockroachPlayerAvoidMixin {

    @Inject(method = {"canUse", "m_8036_"}, remap = false, at = @At("RETURN"), cancellable = true)
    private void buildingbridges$ignoreCrouchingPlayers(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() || !CockroachConfig.bridgeEnabled()) {
            return;
        }
        LivingEntity toAvoid = ((AvoidEntityGoal<?>) (Object) this).toAvoid;
        if (toAvoid instanceof Player player && player.isShiftKeyDown()) {
            cir.setReturnValue(false);
        }
    }
}
