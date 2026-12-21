package com.temog.notminelegacy.buildingbridges.compat.lso;

/**
 * Pure decision rules for the cold damage Mixed Blessings' Freezing deals through LSO. No
 * Minecraft or LSO types, so it can be unit tested without a game.
 *
 * <p>The pacing mirrors LSO's own Frostbite effect ({@code 50 >> amplifier} ticks, 1.0 damage per
 * hit, gated by LSO's difficulty mode) so Freezing hurts like LSO's own cold, never harder.
 */
public final class FreezingDamagePolicy {

    private FreezingDamagePolicy() {}

    /** Ticks between hits at amplifier 0 (LSO Frostbite uses 50; slightly quicker so it reads as a status effect). */
    static final int BASE_INTERVAL = 40;
    /** Fastest allowed pace, so a high amplifier cannot hit every tick. */
    static final int MIN_INTERVAL = 10;
    /** Damage per hit; 1.0 is half a heart, the same as LSO Frostbite. */
    public static final float DAMAGE = 1.0f;

    /** Ticks between hits for an effect amplifier. */
    public static int interval(int amplifier) {
        int shift = Math.max(0, Math.min(amplifier, 4));
        return Math.max(MIN_INTERVAL, BASE_INTERVAL >> shift);
    }

    /**
     * @param modDangerous        LSO {@code DifficultyUtil.isModDangerous()} (false in Peaceful mode)
     * @param healthAboveDifficulty LSO {@code DifficultyUtil.healthAboveDifficulty(player)} (the health floor per mode)
     * @param immune              cold or temperature immunity effect present
     * @param sleeping            LSO never damages sleepers
     * @param lsoFrostbiteActive  LSO's own Frostbite effect is already hurting this player
     * @param effectDuration      remaining duration of the Freezing effect, used as the pacing clock
     */
    public static boolean shouldHurt(boolean modDangerous, boolean healthAboveDifficulty, boolean immune,
                                     boolean sleeping, boolean lsoFrostbiteActive, int effectDuration, int amplifier) {
        if (!modDangerous || !healthAboveDifficulty || immune || sleeping) return false;
        if (lsoFrostbiteActive) return false; // LSO's own cold damage already applies; do not double up
        return effectDuration % interval(amplifier) == 0;
    }
}
