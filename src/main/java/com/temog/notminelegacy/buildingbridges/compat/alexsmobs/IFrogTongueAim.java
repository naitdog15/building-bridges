package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

/**
 * Synced-data bridge between {@link FrogFlyHuntGoal} (server) and {@code FrogTongueAimModelMixin}
 * (client) — added to vanilla {@code Frog} by {@code FrogTongueAimDataMixin}.
 *
 * <p>Vanilla's own {@code FROG_TONGUE} keyframe animation is a fixed, forward-and-down flick
 * (head -60°, tongue stretch straight ahead) calibrated for ground-level food within 1.75 blocks —
 * it has no notion of an actual target direction. For an airborne catch (a hovering
 * {@code alexsmobs:fly}) that reads as the tongue snapping out horizontally, nowhere near the fly.
 * This interface lets the goal publish where the strike should actually aim — captured ONCE at the
 * moment the tongue fires (a real frog's tongue snaps toward where the prey WAS, not a homing beam
 * that tracks it mid-flight) — so the client model can override the fixed animation with a
 * dynamically aimed, dynamically stretched tongue instead.
 *
 * <p>{@code distance <= 0} is the "inactive" sentinel (see {@link #nml$isTongueAimActive()}) — a
 * ground-level native catch (vanilla {@code ShootTongue}) never touches this data, so it simply
 * stays at its default and the model falls back to vanilla's own fixed animation unmodified.
 */
public interface IFrogTongueAim {

    /**
     * @param pitchDeg     Pitch to the target using the same convention as vanilla's own
     *                     {@code LookControl#getXRotD} (negative = up, positive = down).
     * @param yawOffsetDeg Yaw to the target relative to the frog's current body yaw ({@code
     *                     yBodyRot}), same convention as a standard {@code netHeadYaw} parameter.
     * @param distance     3D distance to the target in blocks, already clamped to a sane tongue
     *                     reach.
     */
    void nml$setTongueAim(float pitchDeg, float yawOffsetDeg, float distance);

    /** 0 = tongue fully retracted/hidden, 1 = fully extended at the target. Updated every tick
     *  through the strike so the client sees a smooth reach-and-retract instead of a hard snap. */
    void nml$setTongueProgress(float progress);

    /** Clears the aim back to inactive — call once the strike (or the goal) ends. */
    void nml$clearTongueAim();

    boolean nml$isTongueAimActive();

    float nml$getTonguePitchDeg();

    float nml$getTongueYawOffsetDeg();

    float nml$getTongueDistance();

    float nml$getTongueProgress();
}
