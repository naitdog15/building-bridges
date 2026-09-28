package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.Direction;

/**
 * The one client/server-synced movement mode for the cockroach (plan §2 — one mixin-added
 * {@code SynchedEntityData} byte, same technique as {@code AMFlyLandedStateMixin}). Implemented by
 * {@code AlexsMobsCockroachMovementStateMixin}, on the same {@code EntityCockroach} target the gap
 * mixin already implements {@link CockroachHeldState}/{@link CockroachBurrowState}/
 * {@link CockroachShelterActivityState} on.
 *
 * <p>{@link #buildingbridges$getClimbFace()} points from the roach INTO the wall it is climbing;
 * {@code Direction.DOWN} means "not climbing" (bit-packing's zero value, plan §2).
 */
public interface CockroachMovementState {
    /** Both sides — read from the synced byte. */
    CockroachMoveMode buildingbridges$getMoveMode();

    /** Both sides; {@code Direction.DOWN} when not {@link CockroachMoveMode#CLIMB}. */
    Direction buildingbridges$getClimbFace();

    /**
     * Server only. {@code CLIMB}/{@code FLY} turn gravity off ({@code setNoGravity(true)} + the
     * {@code altNoGravity} flag); {@code WALK} turns it back on. Always calls
     * {@code resetFallDistance()} — a mode switch is never itself a fall.
     */
    void buildingbridges$setMoveMode(CockroachMoveMode mode, Direction climbFace);

    /**
     * Server only; idempotent. The one "drop out of an alt mode right now, no matter who's asking"
     * entry point (goal preemption, the belt-and-braces state-mixin tick, held/burrow/camp/NoAi/
     * passenger/water). Coming out of {@code CLIMB} this pushes the roach off the wall (away from
     * {@link #buildingbridges$getClimbFace()}) and clamps its vertical speed to non-positive before
     * handing off to {@link #buildingbridges$setMoveMode} with {@code WALK}/{@code Direction.DOWN} —
     * gravity then takes over ("land by falling"), which is always safe since AM's cockroach ignores
     * fall damage.
     */
    void buildingbridges$forceWalk();

    /** Server only. The alt-goal heartbeat — call every tick an alt goal is actively driving the
     *  roach. The state mixin's orphan guard force-walks a roach that goes 5 ticks without one. */
    void buildingbridges$markAltDriven();

    /** Server only. Plan §1's {@code isFleeingOrHurt()}: hurt/on fire, a genuine emergency-shelter
     *  situation, or a running spider/threat-avoid or panic goal. True here forces {@code WALK}. */
    boolean buildingbridges$isFleeingOrHurt();

    /** Server only. Plan §1's idle-goal check: false only when every currently running goal is one
     *  of RandomStroll/LookAtPlayer/RandomLookAround/the alt goals themselves, and no targetSelector
     *  goal is running. */
    boolean buildingbridges$hasNonIdleRunningGoal();

    /** Server only — the shared per-roach post-wander cooldown gate. */
    long buildingbridges$getAltCooldownUntil();

    /** Server only. */
    void buildingbridges$setAltCooldownUntil(long gameTime);

    /** Client-observed (render use only) — the mode this roach was in before its most recently
     *  observed mode change. */
    CockroachMoveMode buildingbridges$getPreviousMoveMode();

    /** Client only. Ticks since the last observed mode change, plus {@code partialTick} — the one
     *  input every lane's own eased blend is built from (Pattern A: client-side, deterministic from
     *  the synced byte alone). */
    float buildingbridges$getModeAge(float partialTick);

    /** Client only. The current climb face while {@code CLIMB}, otherwise the face held just before
     *  leaving {@code CLIMB} (so a blend-out has something to rotate back from), otherwise
     *  {@code Direction.DOWN}. */
    Direction buildingbridges$getRenderClimbFace();
}
