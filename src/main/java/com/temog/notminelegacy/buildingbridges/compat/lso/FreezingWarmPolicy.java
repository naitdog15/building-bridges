package com.temog.notminelegacy.buildingbridges.compat.lso;

/**
 * Pure rule for ending Mixed Blessings' Freezing once LSO says the player is no longer cold. No
 * Minecraft or LSO types, so it can be unit tested without a game.
 *
 * <p>The effect needs a short run-up (it chills the body temperature through LSO's freeze timer),
 * so a single NORMAL reading does not end it; only a continuous stretch of {@link #GRACE_TICKS}
 * not-cold ticks does. Any cold reading restarts the count.
 */
public final class FreezingWarmPolicy {

    private FreezingWarmPolicy() {}

    /**
     * Continuous warm ticks (15 s) before the effect and its frost are cleared. Long enough for the
     * effect's own chill (LSO's freeze timer saturates in ~20 s) to show in the target temperature.
     */
    public static final int GRACE_TICKS = 300;

    /** Lower edge of LSO's NORMAL band (midpoint of COLD 10 and NORMAL 20). */
    public static final float NORMAL_FLOOR = 15.0F;

    /**
     * Warm = LSO reads the body NORMAL or hotter AND the target it is heading to is also NORMAL or
     * hotter even with the effect's chill applied, so the effect cannot make this player cold here.
     */
    public static boolean isWarm(float bodyTemperature, float targetTemperature) {
        return bodyTemperature >= NORMAL_FLOOR && targetTemperature >= NORMAL_FLOOR;
    }

    /** Next streak of consecutive not-cold ticks. */
    public static int nextStreak(int streak, boolean notCold) {
        return notCold ? Math.min(streak + 1, GRACE_TICKS) : 0;
    }

    /** True when the streak is long enough that the Freezing effect should end. */
    public static boolean shouldEnd(int streak) {
        return streak >= GRACE_TICKS;
    }
}
