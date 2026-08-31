package com.temog.notminelegacy.buildingbridges.compat.naturalist;

/**
 * Carrier interface implemented by {@code NaturalistVultureCorpseStateMixin} onto Naturalist's
 * {@code Vulture}, exposing a single synced visual-phase value that {@code
 * NaturalistVultureCorpseGoal} (server-only writer) drives and {@code
 * NaturalistVultureAnimationMixin}'s {@code predicate()} branch (client-only reader) consumes to
 * pick the right GeckoLib clip — mirrors the write-goal / read-render-mixin split
 * {@code IAMFlyLandable} uses for the fly's landed flag, for the same reason: the goal owns the
 * corpse reference and all the state-machine logic, the render side only ever needs to know
 * "which pose."
 *
 * <p><b>CRITICAL RULE — no method descriptor on this interface may mention {@code CorpseEntity}
 * or any other whatremains type, ever.</b> This interface is implemented by a mixin that loads
 * whenever Naturalist is present, independent of whether the whatremains module is present at
 * all (per CLAUDE.md's module-dependency switchboard rule: package modules may only couple
 * optionally, never in a way that turns one module's absence into a hard classload failure for
 * another). If a method here took or returned a whatremains type, the JVM would need to resolve
 * that type the moment this interface — and therefore the mixin implementing it — is
 * classloaded, which happens purely off Naturalist's presence. With Naturalist installed and
 * whatremains absent, that resolution would throw {@code NoClassDefFoundError} the instant the
 * vulture entity class loads, breaking Naturalist vultures entirely for a reason that has
 * nothing to do with what the player actually has installed. The corpse reference itself lives
 * exclusively inside the server-side goal object ({@code NaturalistVultureCorpseGoal}), which
 * only classloads when its own defining conditions are met and is free to import whatremains
 * types directly (gated appropriately) since it is not part of this always-loaded surface.
 *
 * <p>Phase is carried as a plain {@code int} ordinal (see {@link
 * com.temog.notminelegacy.buildingbridges.compat.VulturePhase#byOrdinal(int)}), not the enum
 * itself, for two independent reasons that both point the same way: (1) the same classloading
 * argument above — even {@code VulturePhase} itself must never appear directly in a synced-data
 * descriptor that Naturalist-only environments have to resolve without incident, and an
 * {@code int} sidesteps needing to reason about that at all, and (2) Minecraft's
 * {@code SynchedEntityData}/{@code EntityDataSerializers} mechanism syncs primitives and a small
 * fixed set of known types — there is no built-in serializer for an arbitrary enum, so INT is
 * the natural wire representation regardless. Callers translate at the boundary: the goal writes
 * {@code VulturePhase.XYZ.ordinal()}, the animation mixin reads back via {@code byOrdinal(...)}.
 */
public interface INaturalistVultureFeeder {

    /** Current visual phase as a {@code VulturePhase} ordinal (synced, client-readable). */
    int buildingbridges$getVulturePhase();

    /** Sets the current visual phase; expects a {@code VulturePhase} ordinal. Server-side writer
     *  is {@code NaturalistVultureCorpseGoal} only. */
    void buildingbridges$setVulturePhase(int phase);
}
