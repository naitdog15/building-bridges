package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Shared constants + logic for the "loses its grip at low health" mechanic on both Alligator and
 * Crocodile's grab: once the gripping mob's own health drops to this fraction of its max while it
 * still has a passenger, the passenger is forced off and the mob briefly flees (see
 * {@link CrocodilianFleeGoal}) before its normal target/attack goals naturally resume.
 *
 * <p>Scoped to the current grip session, not lifetime health — per explicit user request, a
 * mob that happens to grab someone while already critically low (from an unrelated fight moments
 * earlier, fall damage, drowning, whatever) should not instantly release them the moment it grabs;
 * only damage taken *during this specific grip* that crosses the threshold should trigger it.
 * Callers snapshot health as a "session baseline" the first tick a grip starts (passengers
 * transition from empty to non-empty) and pass it to {@link #shouldEjectForHealth}; the baseline
 * resets to "no session" the instant the mob has no passengers, so a fresh grab — even a re-grab
 * moments after fleeing — always starts a fresh session.
 */
public final class GripEjectionSupport {

    /** Health fraction (of max) at or below which a gripping mob releases its victim. */
    public static final float EJECT_HEALTH_FRACTION = 0.2F;

    /**
     * True only if this grip session started ABOVE the threshold and has since been damaged down
     * to at or below it — i.e. the current target actually hurt it during this grip, rather than
     * it merely already being critical when the grab happened. {@code gripStartHealth < 0} (no
     * session recorded yet) is treated as "not eligible," matching a fresh/first tick of a grip.
     */
    public static boolean shouldEjectForHealth(float gripStartHealth, float currentHealth, float maxHealth) {
        if (gripStartHealth < 0F) return false;
        float threshold = maxHealth * EJECT_HEALTH_FRACTION;
        return gripStartHealth > threshold && currentHealth <= threshold;
    }

    /**
     * How long the post-ejection flee lasts before attack goals are free to take over again —
     * "release, catch its bearings, retarget," not a prolonged retreat. Originally 100 (5s);
     * reduced per feedback that 5s read as far too long ("not even 2 seconds"). Also cut short
     * immediately, regardless of this value, if the fled-from target lands a hit during the flee
     * — see {@link CrocodilianFleeGoal#cancel()}.
     */
    public static final int FLEE_DURATION_TICKS = 24; // 1.2 seconds

    /**
     * True if the gripping mob's OWN target no longer matches the victim it's currently holding —
     * per explicit user request, a grip is tied to actively targeting its victim, so the instant
     * that stops being true (another mob's attack retargeted it, the victim became untargetable —
     * a gamemode switch to creative/spectator trips vanilla's own {@code TargetGoal} revalidation
     * the same way, whatever — or the target was simply cleared to null) the grip releases.
     *
     * <p>Deliberately checked BEFORE the health/terrain ejections below and, unlike them, triggers
     * no flee: those two are "the mob is in trouble, give it a moment to back off," but a target
     * change means the mob's own AI already decided what happens next — fight a new attacker
     * immediately if that's what caused the retarget, or just stand down if the target was cleared
     * — so forcing a flee here would fight the AI's own decision instead of deferring to it.
     */
    public static boolean shouldEjectForTargetChange(LivingEntity currentTarget, Entity grippedVictim) {
        return currentTarget != grippedVictim;
    }

    private GripEjectionSupport() {}
}
