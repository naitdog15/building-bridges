package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Carrier interface implemented by {@code AMFlyLandedStateMixin} onto AM's {@code EntityFly},
 * exposing a synced "settled on a corpse" flag plus a server-only "panic requested" signal.
 * {@link AMFlyCorpseAttractionGoal} is the sole writer of the landed flag (server-only);
 * {@code AMFlyLandedFlutterMixin} (client render pose) and the same state mixin's own ambient-
 * sound suppression are the readers.
 *
 * <p>Deliberately NOT derived from vanilla {@code onGround()} — see
 * {@link AMFlyCorpseAttractionGoal}'s class javadoc for why that turned out to be unreliable in
 * practice (real collision-driven onGround flickers rather than holding steady) and why this
 * explicit, goal-authoritative flag replaced it.
 *
 * <p>The panic-request methods exist so {@code AMFlyHitPanicMixin} (which fires from a hit on
 * {@code LivingEntity}, with no direct reference to the fly's own AI goals) — and, since LB-06,
 * {@code VultureLandingScatter#onVultureLanded}, which sprays a panic request naming the vulture
 * at every fly near a corpse it just landed on — have a way to hand off "react hard, right now"
 * to {@link AMFlyCorpseFleeGoal}, which is the thing that actually consumes the request each
 * tick. Not synced — this is a purely server-side signal between a producer and a goal, never
 * read client-side.
 *
 * <p><b>Expiry (LB-06-07-PLAN-R2 §R2-3, "Round 5" in {@link AMFlyCorpseFleeGoal}'s javadoc).</b>
 * A request is only meaningful to the ONE fly it was actually meant to scare, but
 * {@code VultureLandingScatter} fires it at every fly in a fixed radius regardless of whether
 * that fly is even corpse-engaged — most won't be, and a non-engaged fly correctly never calls
 * {@link #buildingbridges$clearPanicRequest()} at all (see {@link AMFlyCorpseFleeGoal#canUse()}).
 * Without an expiry, that unconsumed request would sit on the fly indefinitely and could
 * resurface as a confusing flee much later, the moment that fly happened to pick up a corpse of
 * its own. {@link #buildingbridges$hasPanicRequest()} therefore self-expires after
 * {@link #PANIC_REQUEST_EXPIRY_TICKS} — a request nobody consumed in time quietly stops being
 * "pending" instead.
 */
public interface IAMFlyLandable {

    /** How long (ticks) a panic request stays live if nothing ever consumes it — see the class
     *  javadoc's Expiry note. 40 ticks (two seconds) is long enough that a genuinely
     *  corpse-engaged fly sees it on its very next {@code canUse()}/{@code tick()} evaluation,
     *  short enough that a non-engaged fly's stale, never-consumed request can't resurface as a
     *  surprise flee long after the scatter that caused it. */
    int PANIC_REQUEST_EXPIRY_TICKS = 40;

    boolean buildingbridges$isLandedOnCorpse();

    void buildingbridges$setLandedOnCorpse(boolean landed);

    /** Marks a hard panic reaction as pending, optionally naming the entity to flee from — the
     *  attacking player ({@code AMFlyHitPanicMixin}), or — since LB-06 — a vulture that just
     *  landed on the corpse this fly may or may not be engaged with
     *  ({@code VultureLandingScatter}). Stamps the fly's current tick count so
     *  {@link #buildingbridges$hasPanicRequest()} can expire it — see the class javadoc. */
    void buildingbridges$requestPanic(@Nullable Entity source);

    /** True while a panic reaction is pending, hasn't been consumed yet, AND hasn't expired (see
     *  the class javadoc's Expiry note) — false for "never requested" and for "requested too long
     *  ago" alike, so callers don't need to check both. */
    boolean buildingbridges$hasPanicRequest();

    /** Clears the pending panic request and returns whatever entity it named (may be null) — call
     *  exactly once per request, when actually acting on it. */
    @Nullable
    Entity buildingbridges$clearPanicRequest();
}
