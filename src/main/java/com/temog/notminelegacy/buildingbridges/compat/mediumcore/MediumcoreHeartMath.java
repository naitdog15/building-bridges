package com.temog.notminelegacy.buildingbridges.compat.mediumcore;

/**
 * Pure arithmetic for restoring Mediumcore-lost max health. No Minecraft types, so it can be unit
 * tested without a game.
 *
 * <p>Mediumcore keeps what it has taken as one non-positive number M (HP) on its own ADDITION
 * modifier on max health. Restoring only ever moves M toward 0, so it can never grant more than
 * Mediumcore took, and every other mod's max-health modifier is left alone.
 */
public final class MediumcoreHeartMath {

    private MediumcoreHeartMath() {}

    /** HP Mediumcore has taken for a modifier value m (never negative). */
    public static float lost(double m) {
        return m < 0.0 ? (float) -m : 0.0F;
    }

    /** HP actually restored: the configured amount, capped at what is missing, never negative. */
    public static float restore(float configuredHp, double m) {
        if (!(configuredHp > 0.0F)) return 0.0F;
        return Math.min(configuredHp, lost(m));
    }

    /** The modifier value after restoring: m moved toward 0, never above 0. */
    public static double after(double m, float restoredHp) {
        return Math.min(0.0, m + restoredHp);
    }

    /** Part of a tier amount left after restoring lost max health; this becomes temporary hearts. */
    public static float overflow(float tierHp, double m) {
        if (!(tierHp > 0.0F)) return 0.0F;
        return Math.max(0.0F, tierHp - restore(tierHp, m));
    }

    /** Temporary pool after a grant: grows by the overflow, capped. Never shrinks. */
    public static float poolAfterGrant(float pool, float overflowHp, float capHp) {
        float p = Math.max(0.0F, pool);
        if (!(overflowHp > 0.0F)) return p;
        return Math.max(p, Math.min(capHp, p + overflowHp));
    }

    /** HP of the pool that a grant would add (what a preview shows). */
    public static float tempGranted(float pool, float overflowHp, float capHp) {
        return poolAfterGrant(pool, overflowHp, capHp) - Math.max(0.0F, pool);
    }

    /** HP of a hit the pool soaks up (it is spent before normal health). */
    public static float absorbed(float pool, float damage) {
        if (!(pool > 0.0F) || !(damage > 0.0F)) return 0.0F;
        return Math.min(pool, damage);
    }

    /** The most a heal may add: health never rises above the normal max (the pool is never refilled). */
    public static float healAllowed(float health, float normalMax, float amount) {
        if (!(amount > 0.0F)) return 0.0F;
        return Math.max(0.0F, Math.min(amount, normalMax - health));
    }

    /** A red heart is worth eating: max health is missing (Mediumcore took some) or health is below the normal max. */
    public static boolean redUseful(float lostHp, float health, float normalMax) {
        return lostHp > 0.0F || health < normalMax;
    }

    /** The most a red heart heals: its configured amount, never negative (the heart itself would heal more than that). */
    public static float redHeal(float heartHeal, float configuredHeal) {
        return Math.min(Math.max(0.0F, heartHeal), Math.max(0.0F, configuredHeal));
    }

    /** Heal that fills health up to the normal max (never below what the heart itself heals). */
    public static float redFullHeal(float heartHeal, float health, float normalMax) {
        return Math.max(Math.max(0.0F, heartHeal), Math.max(0.0F, normalMax - health));
    }

    /** Whole temporary containers (hearts) a pool of this size shows; a partial heart still has its container. */
    public static int containers(float pool) {
        return pool > 0.0F ? (int) Math.ceil(pool / 2.0F) : 0;
    }

    /**
     * Mediumcore's modifier after a death, computed from ONLY the base 20 plus its own initial and
     * health modifiers, never other mods' max health. Mediumcore itself measures the whole attribute
     * (canisters, life shards, the temp pool), so a death would turn those into "lost" health.
     *
     * @param mBefore    Mediumcore's modifier before the death (0 or negative)
     * @param ownBase    base value + Mediumcore's initial (starting health) modifier, e.g. 20
     */
    public static double afterDeath(double mBefore, double ownBase, double decrease, double min, double max) {
        double total = ownBase + mBefore;
        double target = Math.max(min, Math.min(max, total - decrease));
        return mBefore + (target - total);
    }
}
