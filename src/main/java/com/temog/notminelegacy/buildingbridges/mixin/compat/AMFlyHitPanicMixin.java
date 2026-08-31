package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMFlyLandable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * A player hitting a corpse-fly should scare it (and any flies nearby) off HARD — no grace, no
 * "is the player being noisy" nuance, just an immediate panic reaction — per direct user request.
 * Targets vanilla {@code LivingEntity#hurt(DamageSource, float)} (the only such declaration on
 * that class — no overload ambiguity, confirmed against
 * {@code reference/forge-1.20.1-mapped-src/net/minecraft/world/entity/LivingEntity.java}), scoped
 * entirely via an {@code instanceof EntityFly} check in the handler body — this mixin has zero
 * effect on any other entity's hurt() call. Not cancellable: the fly still takes damage normally,
 * this only reacts to it as a side effect.
 *
 * <p>Only reacts to PLAYER-caused damage ({@code source.getEntity() instanceof Player}) — matches
 * "when hitting flies" specifically, not environmental damage (fall, fire, etc.).
 *
 * <p>"Neighbouring flies should do the same and release" — the hit fly AND every other
 * {@code EntityFly} within {@link #NEIGHBOR_PANIC_RADIUS} both get the same panic request, naming
 * the SAME attacking player as the thing to flee from (they're all reacting to the same threat).
 * This is a real {@code getEntitiesOfClass} scan, but it only ever runs once per actual hit — a
 * rare, player-triggered event, not a per-tick cost like the goals' own scans have to worry about.
 *
 * <p>Doesn't act on the fly directly — just hands a request off via {@link IAMFlyLandable}
 * (implemented by {@code AMFlyLandedStateMixin}); {@code AMFlyCorpseFleeGoal} is what actually
 * consumes it and drives the flee, unconditionally and without its usual noise/crouch gating,
 * scoped (like the rest of that goal) to corpse-engaged flies only — see that goal's own javadoc.
 */
@Mixin(LivingEntity.class)
public abstract class AMFlyHitPanicMixin {

    /** How far a hit fly's panic ripples out to nearby flies — roughly the same scale as this
     *  bridge's other corpse-fly radii (spawn/attraction radius is 6 blocks). */
    private static final double NEIGHBOR_PANIC_RADIUS = 5.0D;

    @Inject(method = "hurt", at = @At("HEAD"))
    private void buildingbridges$panicOnPlayerHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof EntityFly hitFly)) {
            return;
        }
        if (!(source.getEntity() instanceof Player attacker)) {
            return;
        }

        ((IAMFlyLandable) hitFly).buildingbridges$requestPanic(attacker);

        AABB nearby = hitFly.getBoundingBox().inflate(NEIGHBOR_PANIC_RADIUS);
        List<EntityFly> neighbors = hitFly.level().getEntitiesOfClass(EntityFly.class, nearby,
                other -> other != hitFly && other.isAlive());
        for (EntityFly neighbor : neighbors) {
            ((IAMFlyLandable) neighbor).buildingbridges$requestPanic(attacker);
        }
    }
}
