package com.temog.notminelegacy.buildingbridges.compat.wildscapes;

/**
 * Pure rules for the escalating durability drain of Wildscapes' Illusionist Necklace. No Minecraft or Wildscapes
 * types, so it can be unit tested without a game.
 *
 * <p>Wildscapes itself takes 1 durability per second while the necklace is active. This adds an activation cost and
 * an extra per-second drain that rises the longer the player stays invisible without a real break:
 * <pre>
 *   total rate for streak second n (1-based) = min(maxRate, baseRate + (n - 1) / stepSeconds)
 *   extra drained at the end of that second   = total rate - 1   (Wildscapes' own 1 is already counted)
 * </pre>
 * Going inactive for {@code resetAfterSeconds} in a row forgets the streak. A shorter break keeps it, but turning the
 * necklace on again still pays the activation cost.
 */
public final class NecklaceDrainState {

    /** Durability Wildscapes itself takes per second of use; the extra drain is the total rate minus this. */
    public static final int WILDSCAPES_OWN_PER_SECOND = 1;

    /** Ticks in a second. */
    public static final int TICKS_PER_SECOND = 20;

    /** Streak seconds stop counting here (the rate has long since hit its cap). Keeps the counter far from overflow. */
    static final int MAX_STREAK_SECONDS = 1_000_000;

    /** Settings for one tick. */
    public record Params(int activationCost, int baseRate, int stepSeconds, int maxRate, int resetAfterSeconds) {
        public Params {
            activationCost = Math.max(0, activationCost);
            baseRate = Math.max(WILDSCAPES_OWN_PER_SECOND, baseRate);
            stepSeconds = Math.max(1, stepSeconds);
            maxRate = Math.max(baseRate, maxRate);
            resetAfterSeconds = Math.max(1, resetAfterSeconds);
        }
    }

    /** Whether the necklace was active on the previous tick. */
    public boolean active;
    /** Whole seconds of active use in the current streak. */
    public int streakSeconds;
    /** Active ticks inside the second being counted (0..19). */
    public int secondTicks;
    /** Consecutive inactive ticks since the streak last ran. */
    public int idleTicks;

    /** Total durability per second (Wildscapes' own included) for streak second {@code n}, 1-based. */
    public static int totalRate(int n, Params p) {
        int second = Math.max(1, n);
        long rate = (long) p.baseRate() + (second - 1) / p.stepSeconds();
        return (int) Math.min(rate, p.maxRate());
    }

    /** Extra durability to take at the end of streak second {@code n}, on top of Wildscapes' own. */
    public static int extraForSecond(int n, Params p) {
        return Math.max(0, totalRate(n, p) - WILDSCAPES_OWN_PER_SECOND);
    }

    /** How much of {@code want} can be taken without leaving the item at or below max-1 durability left. */
    public static int clampDrain(int want, int damage, int maxDamage) {
        return Math.max(0, Math.min(want, maxDamage - 1 - damage));
    }

    /** True when there is nothing worth keeping on the player. */
    public boolean isEmpty() {
        return !active && streakSeconds == 0 && secondTicks == 0;
    }

    public void reset() {
        active = false;
        streakSeconds = 0;
        secondTicks = 0;
        idleTicks = 0;
    }

    /**
     * Advances one tick.
     *
     * @param activeNow whether the necklace is active this tick (sneaking with a usable necklace in either hand)
     * @return the extra durability to take this tick (0 on most ticks), before clamping to the item
     */
    public int tick(boolean activeNow, Params p) {
        int drain = 0;
        if (activeNow) {
            if (!active) {
                drain += p.activationCost();
            }
            active = true;
            idleTicks = 0;
            if (++secondTicks >= TICKS_PER_SECOND) {
                secondTicks = 0;
                if (streakSeconds < MAX_STREAK_SECONDS) {
                    streakSeconds++;
                }
                drain += extraForSecond(streakSeconds, p);
            }
        } else {
            active = false;
            if (streakSeconds > 0 || secondTicks > 0) {
                if (++idleTicks >= p.resetAfterSeconds() * TICKS_PER_SECOND) {
                    streakSeconds = 0;
                    secondTicks = 0;
                    idleTicks = 0;
                }
            } else {
                idleTicks = 0;
            }
        }
        return drain;
    }
}
