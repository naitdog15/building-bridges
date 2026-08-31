package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes a corpse a non-solid obstacle for entities too small to plausibly be blocked by one — a
 * fly, a baby mob, etc. can't push a body (see {@link CorpseEntity#push(Entity)}), and per direct
 * user request they shouldn't be physically stopped by one either. {@code whatremains} is a
 * first-party module bundled in this same jar (not an optional external mod — see CLAUDE.md's
 * modId table), so {@link CorpseEntity} is imported directly with no runtime gate, same precedent
 * as every other BuildingBridges class already touching it.
 *
 * <p>Targets {@code Entity#canCollideWith(Entity)} — the actual per-pair gate vanilla's real-time
 * movement collision consults ({@code EntityGetter#getEntityCollisions} calls
 * {@code mover::canCollideWith} as its filter predicate; traced through the vanilla source rather
 * than guessed). This is deliberately NOT the same thing as pathfinding avoidance — vanilla ground
 * mobs never consider entities during route planning at all
 * ({@code PathNavigationRegion#getEntityCollisions} unconditionally returns an empty list, for
 * every mob, every entity, always), so no path is ever actually planned "around" the corpse. What
 * this achieves instead is simpler and was explicitly requested over building real avoidance
 * pathfinding from scratch: a small mover's real-time collision resolution just never registers
 * the corpse as solid in the first place, so it walks through the space rather than bumping to a
 * stop against it.
 *
 * <p>Narrowly scoped: only fires when one side of the pair is specifically a {@link CorpseEntity},
 * so this has zero effect on any other entity-vs-entity collision interaction in the game. Reuses
 * {@link CorpseEntity#isTooSmallToInteract(Entity)} — the exact same volume threshold
 * {@code push()} already uses, rather than a second, potentially-drifting copy of it.
 *
 * <p><b>Both directions matter, not just one.</b> {@code canCollideWith(Entity)} is asymmetric —
 * {@code A.canCollideWith(B)} and {@code B.canCollideWith(A)} are two separate calls, each with a
 * different {@code this}/{@code other}. A first cut only handled "the mover asks whether it
 * collides with a corpse" ({@code other instanceof CorpseEntity}) — which correctly stops e.g. a
 * fly from treating the corpse as solid, but left the REVERSE direction untouched: the corpse's own
 * per-tick movement resolution (gravity/settling, itself a normal {@code Mob}) calls
 * {@code corpse.canCollideWith(fly)}, where {@code this} IS the corpse and {@code other} is the
 * fly — a call the first cut's {@code other instanceof CorpseEntity} check never matches, so it fell
 * through to vanilla's default ({@code true}, since {@code LivingEntity} makes flies collidable).
 * The corpse kept treating an overlapping fly as a solid obstacle from ITS OWN side and got shoved
 * trying to resolve the overlap — worse with several flies landed at once, each an independent
 * overlap to resolve against. Both directions are now checked explicitly.
 *
 * <p><b>A second, independent push path also needed fixing.</b> {@code LivingEntity#pushEntities()}
 * runs on EVERY entity's own tick, and {@code LivingEntity#doPush} always calls
 * {@code other.push(this)} — so whichever entity's OWN {@code pushEntities()} scan finds the other
 * is the one whose {@code push(Entity)} actually executes. The corpse's own scan finding a nearby
 * fly calls {@code fly.push(corpse)} — resolving to plain {@code LivingEntity.push} →
 * generic {@code Entity.push(Entity)} (`.../Entity.java:1433`), which {@code EntityFly} never
 * overrides. That generic method applies velocity to BOTH sides unconditionally, completely
 * bypassing {@code CorpseEntity#push(Entity)}'s own volume check — that override is only ever
 * entered when the corpse is the RECEIVER of the call (i.e. when the OTHER entity's scan found the
 * corpse), not when the corpse's own scan found something else. {@code EntitySelector#pushableBy}
 * (pushEntities' candidate filter) only checks {@code isPushable()}, not size or
 * {@code canCollideWith}, so this path isn't blocked upstream either. Fixed here by cancelling
 * generic {@code Entity#push(Entity)} outright whenever one side is a corpse and the other is too
 * small, regardless of which side's {@code push} call was the entry point.
 */
@Mixin(Entity.class)
public abstract class CorpseSmallEntityCollisionMixin {

    @Inject(method = "canCollideWith", at = @At("RETURN"), cancellable = true)
    private void buildingbridges$ignoreSmallMovers(Entity other, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) {
            return;
        }
        Entity self = (Entity) (Object) this;
        if (other instanceof CorpseEntity corpse) {
            // self asks whether it collides with a corpse — suppress if self is too small.
            if (corpse.isTooSmallToInteract(self)) {
                cir.setReturnValue(false);
            }
        } else if (self instanceof CorpseEntity corpse) {
            // the corpse itself asks whether it collides with `other` — suppress if `other` is too small.
            if (corpse.isTooSmallToInteract(other)) {
                cir.setReturnValue(false);
            }
        }
    }

    // Explicit descriptor required — Entity declares a second, unrelated push(double,double,double)
    // overload, and a bare "push" name would be ambiguous between the two.
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$suppressSmallEntityCorpsePush(Entity other, CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (self instanceof CorpseEntity corpse) {
            if (corpse.isTooSmallToInteract(other)) {
                ci.cancel();
            }
        } else if (other instanceof CorpseEntity corpse) {
            if (corpse.isTooSmallToInteract(self)) {
                ci.cancel();
            }
        }
    }
}
