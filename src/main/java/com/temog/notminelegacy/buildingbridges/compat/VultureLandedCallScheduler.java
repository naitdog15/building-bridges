package com.temog.notminelegacy.buildingbridges.compat;

import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;

/**
 * Server-side scheduler for the vulture landed-state "purring" call (vulture-purr plan,
 * 2026-08-26, sections D4+D5) — shared, species-neutral machinery for BOTH
 * {@code naturalist:vulture}'s two landed goals ({@code NaturalistVultureCorpseGoal},
 * {@code NaturalistVultureBeakFeedGoal}) and {@code alexsmobs:soul_vulture}'s single goal
 * ({@code AMSoulVultureCorpseGoal}).
 *
 * <p>Lives in the shared, species-neutral {@code buildingbridges.compat} package — the plan first
 * framed this as "share a small server-side scheduler helper between the two Naturalist goals,"
 * but operating purely on the vanilla {@link Mob} supertype (never importing Naturalist's
 * {@code Vulture} or Alex's Mobs' {@code EntitySoulVulture}) is the single safest form of
 * cross-module sharing this project's own dependency rules describe (CLAUDE.md's "no class
 * reference at all" is the first-preference option, ahead of a ModList-gated compat class) — and
 * it happens to cover all three landed call sites for free rather than just the two the plan
 * named. See {@link VulturePhase}'s own classloading-contract javadoc for the established
 * precedent of a plain, dependency-free class in this exact package doing double duty across
 * species (and {@link CorpseVultureAccessibility} for the same "species-neutral, lives directly
 * under {@code compat}" placement rule).
 *
 * <p><b>One instance per goal, not a shared/global table.</b> Each of the three goal classes owns
 * its own {@code private final VultureLandedCallScheduler} field, constructed once for that goal's
 * whole lifetime — no map keyed by entity id, no mixin-carried field, no new synced state.
 * Naturalist's two landed episodes (this goal's own PERCHED/FEEDING/EATING while still on the
 * corpse, and the separate, later {@code NaturalistVultureBeakFeedGoal} episode after an
 * interrupted meal forces the bird to land elsewhere) are never simultaneous and never need to
 * share a literal countdown value — what they share is the ALGORITHM (hold
 * {@link Mob#ambientSoundTime} down while landed, then on expiry pick purr or the native ambient
 * call, restore the timer on exit), not one stateful object.
 *
 * <p><b>Why no mixin/synced state is needed at all</b> — see the plan's own "Sol's critique
 * dissolved D5 entirely" section: {@code Entity#playSound} calls {@code level.playSound(null, ...)},
 * and a client-side {@code ClientLevel} only ever produces audio when that player argument IS the
 * local player — passing {@code null} fails that test, so a remote/client entity's own
 * {@code baseTick()} attempt is silently inaudible regardless. Only {@code ServerLevel} actually
 * broadcasts. The whole feature is therefore effectively server-side already, so a plain
 * server-only field is sufficient and no client-readable phase needed to be added.
 *
 * <p><b>Taking control of {@link Mob#ambientSoundTime}.</b> Vanilla's own {@code Mob#baseTick()}
 * independently rolls a growing chance to call {@code playAmbientSound()} every tick, keyed off
 * that same public field. Re-pinning it to {@code -getAmbientSoundInterval()} on every landed tick
 * (not just once, at entry) keeps that roll permanently at its lowest, freshly-reset value
 * regardless of tick ordering between this scheduler and the entity's own {@code baseTick()}
 * within the same game tick, so {@code baseTick()} can never independently fire while this
 * scheduler is active. {@link #exitLanded} leaves the field at that exact same value when control
 * is released, which is indistinguishable from vanilla's own post-ambient-sound reset — a
 * flushed/taken-off bird goes quiet immediately and its native ambient timer resumes counting up
 * completely normally afterward.
 */
public final class VultureLandedCallScheduler {

    /**
     * Fraction of landed-call resolutions that play the custom purr rather than the species' own
     * native {@link Mob#playAmbientSound()}. Fixed at the user-interviewed 75:25 ratio rather than
     * config-exposed — like {@code NaturalistVultureCorpseGoal#shouldYieldToNativeTheft}'s
     * "literal copy of native precondition, intentionally not config-driven" precedent, this is a
     * settled design decision, not a gameplay tuning knob. Because exactly one outcome is chosen
     * per expiry (never two independent per-branch rolls), this produces a real 75:25 EVENT ratio,
     * not two probabilities that could both fire or both miss on the same expiry.
     */
    private static final double PURR_CHANCE = 0.75D;

    /**
     * Slight per-call pitch variation (interview spec item 1: "a ~1-2s clip replayed on a jittered
     * interval ... with slight pitch variation"). An implementation nicety rather than a gameplay
     * knob, so this is a constant, not a {@code VultureConfig} value.
     */
    private static final float PURR_PITCH_MIN = 0.92F;
    private static final float PURR_PITCH_MAX = 1.08F;

    /** True while this scheduler is actively holding the entity's native ambient timer down. */
    private boolean active;
    /** Ticks remaining until the next landed-call resolution. Only meaningful while {@link #active}. */
    private int callCooldown;

    /**
     * Begins a fresh landed episode: picks the first jittered delay (this doubles as the "initial
     * randomised delay" the plan asks for — see {@code VultureConfig#LANDED_CALL_INTERVAL_MAX_TICKS}'s
     * own javadoc for why a fresh per-instance random draw is enough; multiple birds landing on
     * the same tick each draw independently from their own {@code Mob#getRandom()} stream) and
     * starts holding {@link Mob#ambientSoundTime} down.
     *
     * <p>A no-op if already active, so calling it again on an interior phase transition
     * (Naturalist's PERCHED -&gt; FEEDING -&gt; EATING) does NOT reset the countdown — callers must
     * call this exactly once, at the landed/non-landed boundary, and {@link #tick} on every landed
     * tick in between; see the calling goal classes for the exact call sites.
     */
    public void enterLanded(Mob mob) {
        if (active) {
            return;
        }
        active = true;
        callCooldown = randomInterval(mob);
        pinAmbientTimer(mob);
    }

    /**
     * Advances one landed tick. Callers must invoke this AFTER their own per-tick phase
     * validation/flush check has already decided the bird remains genuinely landed this tick —
     * calling it any earlier can let a purr resolve on the very tick a flush/takeoff is also
     * decided in the same method (see the plan's own explicit warning about this). Re-pins the
     * ambient timer on every call, not just at {@link #enterLanded}, so the "held down" guarantee
     * survives regardless of tick ordering against the entity's own {@code baseTick()}.
     *
     * <p>Defensively calls {@link #enterLanded} itself if not already active, so a caller that
     * forgets the explicit entry call still behaves safely rather than resolving against a stale
     * or zero countdown — this is a safety net, not the intended call pattern.
     *
     * @param mob        the landed vulture (either species)
     * @param purrSound  this species' purr {@code SoundEvent}
     * @param purrVolume this species' configured purr volume
     */
    public void tick(Mob mob, SoundEvent purrSound, float purrVolume) {
        if (!active) {
            enterLanded(mob);
        }
        pinAmbientTimer(mob);

        if (--callCooldown > 0) {
            return;
        }
        callCooldown = randomInterval(mob);

        if (mob.getRandom().nextDouble() < PURR_CHANCE) {
            // level.playSound(...) bypasses Entity#playSound's own isSilent() check -- unlike the
            // native branch below (Mob#playAmbientSound() -> Entity#playSound() self-guards this),
            // this branch must test it explicitly.
            if (!mob.isSilent()) {
                float pitch = PURR_PITCH_MIN
                        + mob.getRandom().nextFloat() * (PURR_PITCH_MAX - PURR_PITCH_MIN);
                // Entity-bound overload (Level#playSound(Player, Entity, ...)), not the coordinate
                // one: the resulting client-side sound instance follows the bird and stops on
                // removal, rather than a fixed instance left playing from an empty patch of air
                // once the bird moves on or dies. getSoundSource(), never a hardcoded
                // SoundSource.NEUTRAL, so a Soul Vulture's HOSTILE category still respects the
                // player's Hostile Creatures volume slider.
                mob.level().playSound(null, mob, purrSound, mob.getSoundSource(), purrVolume, pitch);
            }
        } else {
            // Self-guards isSilent() internally (Entity#playSound); no extra check needed here.
            mob.playAmbientSound();
        }
    }

    /**
     * Ends the landed episode, restoring {@link Mob#ambientSoundTime} to the same value vanilla's
     * own {@code Mob#resetAmbientSoundTime()} would leave it at, so the native ambient timer
     * resumes counting up normally afterward. A no-op if not currently active, so callers may call
     * this defensively from every takeoff/flush transition AND from {@code stop()} without needing
     * to track whether a landed episode was actually in progress at the time.
     */
    public void exitLanded(Mob mob) {
        if (!active) {
            return;
        }
        active = false;
        callCooldown = 0;
        pinAmbientTimer(mob);
    }

    private void pinAmbientTimer(Mob mob) {
        mob.ambientSoundTime = -mob.getAmbientSoundInterval();
    }

    private int randomInterval(Mob mob) {
        int min = VultureConfig.LANDED_CALL_INTERVAL_MIN_TICKS.get();
        int max = VultureConfig.getEffectiveLandedCallIntervalMaxTicks();
        return min + mob.getRandom().nextInt(max - min + 1);
    }
}
