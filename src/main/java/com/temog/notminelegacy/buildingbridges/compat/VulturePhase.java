package com.temog.notminelegacy.buildingbridges.compat;

/**
 * Shared visual-phase vocabulary for the vulture-corpse-feeding feature, common to BOTH species
 * ({@code naturalist:vulture} and {@code alexsmobs:soul_vulture}) even though only one of them
 * actually syncs it.
 *
 * <p>The state machine both species' server-side goals drive is: acquire a target, orbit it,
 * commit to landing, sit on the corpse, actively feed, then flush back into the air — hence
 * {@code IDLE → CIRCLING → DESCENDING → PERCHED → FEEDING → TAKEOFF}. Keeping one enum for both
 * species (rather than two parallel copies) means the animation-side consumer and the goal-side
 * producer agree on ordinal layout by construction, and a future third vulture-like consumer has
 * one obvious vocabulary to reuse instead of inventing its own.
 *
 * <p><b>{@link #EATING} (appended, Naturalist-only).</b> A visible-beak-food sub-state distinct
 * from {@link #FEEDING}: {@code FEEDING} is the recurring peck-at-the-corpse cycle, while
 * {@code EATING} is the much shorter "actually swallowing a real held food item" moment — driven
 * either by {@code NaturalistVultureCorpseGoal} while still perched on a corpse, or by the
 * separate {@code NaturalistVultureBeakFeedGoal} after the bird has left the corpse entirely and
 * lands elsewhere to finish its meal. Appended at the END of the enum rather than inserted
 * alongside {@code FEEDING} — see the classloading/ordinal-stability contract below; this ordinal
 * crosses a synced-data boundary, so existing ordinals (0-5) must never shift.
 *
 * <p><b>Only Naturalist actually syncs this.</b> {@code naturalist:vulture} is GeckoLib-animated
 * and needs the phase mirrored client-side to drive {@code predicate()} (see
 * {@code INaturalistVultureFeeder}, implemented by a mixin that carries this ordinal over synced
 * entity data). {@code alexsmobs:soul_vulture} is explicitly NOT given a client-synced phase or
 * any bespoke feed animation — that is a deliberate scope decision (plan §6f), not an oversight:
 * {@code EntitySoulVulture} isn't a GeckoLib entity, has its own native
 * {@code flyProgress}/{@code tackleProgress} model, and adding a real feed pose would require a
 * whole new model mixin out of proportion to the ask. Soul Vulture's goal still tracks phase
 * internally (as a plain server-side field, not this synced carrier) purely to drive its own
 * state-machine logic — it just never needs to hand that value to a renderer.
 *
 * <p><b>Classloading contract — read before adding anything to this file.</b> This enum must be
 * safe to classload in any runtime configuration: with only Naturalist present, with only
 * Alex's Mobs present, with both, or with neither (in which case nothing ever references it, but
 * it must still not explode if something does). That means it may NEVER import a third-party
 * class (Naturalist's {@code Vulture}, AM's {@code EntitySoulVulture}) or a whatremains class
 * ({@code CorpseEntity}) — doing so would turn a "just an enum" reference into a hard classload
 * dependency on whichever mod defines that import, defeating the entire point of carrying phase
 * as a plain {@code int} ordinal across the mixin boundary (see {@code INaturalistVultureFeeder}
 * for the matching rule on the carrier interface). Keep this file exactly what it looks like: a
 * closed, dependency-free vocabulary.
 */
public enum VulturePhase {
    IDLE, CIRCLING, DESCENDING, PERCHED, FEEDING, TAKEOFF, EATING;

    private static final VulturePhase[] BY_ORDINAL = values();

    /**
     * Resolves a raw ordinal (as carried over synced entity data, or read back from a
     * server-side {@code int} field) back to a {@link VulturePhase}, clamping anything outside
     * the valid range to {@link #IDLE} rather than throwing.
     *
     * <p>This defensiveness matters specifically because the ordinal crosses a synced-data /
     * mixin boundary where a version-drift or partial-load situation (see plan §6g's
     * "GeckoLib ignores unknown bones silently" precedent) could hand back a stale or
     * out-of-range value; falling back to the idle pose is always a safe default, whereas an
     * {@link ArrayIndexOutOfBoundsException} on every render tick would not be.
     */
    public static VulturePhase byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < BY_ORDINAL.length ? BY_ORDINAL[ordinal] : IDLE;
    }
}
