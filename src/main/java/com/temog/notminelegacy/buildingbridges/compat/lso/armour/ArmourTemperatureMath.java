package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

/**
 * Pure arithmetic of the Armour Temperature bridge (no Minecraft or LSO types, so a plain-Java check can run it).
 *
 * <p>Two levers, both only on the armour's bad side and never inside the comfortable range:
 * <ul>
 *   <li><b>Target shift</b>: warm armour pushes a hot target higher, cool armour pushes a cold target lower, ramped in
 *       from the edge of the comfortable band so nothing acts between {@code 20 - half} and {@code 20 + half}.</li>
 *   <li><b>Speed</b>: a multiplier on the body-temperature step toward the bad side, only once the body is already outside
 *       15..25 and only while it keeps moving that way. Recovery is never touched.</li>
 * </ul>
 * Caps are over the whole outfit, not per set, and hold whatever the strength settings are.
 */
public final class ArmourTemperatureMath {
    private ArmourTemperatureMath() {}

    /** Penalty degrees = resistance / this (Lane C's rule: a third of the full set's opposite-kind resistance). */
    public static final float PENALTY_DIVISOR = 3.0f;
    /** Whole-outfit caps, degrees. */
    public static final float WARM_CAP = 2.0f;
    public static final float COOL_CAP = 2.0f;
    public static final float METAL_CAP = 1.0f;
    /** Speed bonus of a FULL set (sum of slot shares = 1): themed x1.3, plain metal x1.1. */
    public static final float THEMED_SPEED_BONUS = 0.3f;
    public static final float METAL_SPEED_BONUS = 0.1f;
    /** Hard cap of the speed multiplier. */
    public static final float SPEED_CAP = 1.5f;
    /** Body temperature edges of LSO's NORMAL band: speed acts only below the cold edge / at or above the hot edge. */
    public static final float BODY_COLD_EDGE = 15.0f;
    public static final float BODY_HOT_EDGE = 25.0f;
    public static final float NEUTRAL = 20.0f;

    /** Share of a full set's value carried by each armour slot (LSO's own split). */
    public static float slotShare(String slot) {
        return switch (slot) {
            case "head" -> 0.25f;
            case "chest" -> 0.375f;
            case "legs" -> 0.25f;
            case "feet" -> 0.125f;
            default -> 0.0f;
        };
    }

    public static float smooth(float x) {
        float c = Math.min(1.0f, Math.max(0.0f, x));
        return c * c * (3.0f - 2.0f * c);
    }

    /** Whole-outfit warm penalty: raw sum x strength, never above {@link #WARM_CAP}. */
    public static float warmPenalty(float rawSum, float strength) {
        return Math.min(WARM_CAP, Math.max(0.0f, rawSum) * Math.max(0.0f, strength));
    }

    /** Whole-outfit cool penalty: min(2.0, themed + min(1.0, metal)) after the strength, so strength 2 cannot break the caps. */
    public static float coolPenalty(float themedRaw, float metalRaw, float strength) {
        float s = Math.max(0.0f, strength);
        return Math.min(COOL_CAP, Math.max(0.0f, themedRaw) * s + Math.min(METAL_CAP, Math.max(0.0f, metalRaw) * s));
    }

    /**
     * The target-shift term to add to the temperature LSO has already summed.
     *
     * @param t0    incoming sum plus the resistance LSO already applied (and the bridge's own protection)
     * @param warm  whole-outfit warm penalty
     * @param cool  whole-outfit cool penalty
     * @param half  comfort half width (target is comfortable between 20 - half and 20 + half)
     * @param ramp  degrees over which the penalty grows from zero to its full value beyond the comfort edge
     */
    public static float shift(float t0, float warm, float cool, float half, float ramp) {
        float r = Math.max(0.01f, ramp);
        float add = 0.0f;
        if (warm > 0.0f && t0 > NEUTRAL + half) {
            add += warm * smooth((t0 - (NEUTRAL + half)) / r);
        }
        if (cool > 0.0f && t0 < NEUTRAL - half) {
            add -= cool * smooth(((NEUTRAL - half) - t0) / r);
        }
        return add;
    }

    /** Whole-outfit warm penalty with extra raw degrees from an add-on (already final, not scaled by the strength), still capped at 2.0. */
    public static float warmPenaltyPlus(float rawSum, float strength, float extra) {
        return Math.min(WARM_CAP, Math.max(0.0f, rawSum) * Math.max(0.0f, strength) + Math.max(0.0f, extra));
    }

    /** Whole-outfit cool penalty with extra themed degrees from an add-on, still capped: min(2.0, themed x s + extra + min(1.0, metal x s)). */
    public static float coolPenaltyPlus(float themedRaw, float metalRaw, float strength, float extraThemed) {
        float s = Math.max(0.0f, strength);
        return Math.min(COOL_CAP, Math.max(0.0f, themedRaw) * s + Math.max(0.0f, extraThemed) + Math.min(METAL_CAP, Math.max(0.0f, metalRaw) * s));
    }

    /**
     * The target change of a GOOD side: a cooling amount lowers a target above 20 and a warming amount raises one below 20, each by at most its degrees and
     * never past 20 (clamped to the gap, like LSO's own resistance). The two never fight: they act on opposite sides of 20.
     */
    public static float goodShift(float t0, float goodCool, float goodWarm) {
        if (t0 > NEUTRAL && goodCool > 0.0f) {
            return -Math.min(goodCool, t0 - NEUTRAL);
        }
        if (t0 < NEUTRAL && goodWarm > 0.0f) {
            return Math.min(goodWarm, NEUTRAL - t0);
        }
        return 0.0f;
    }

    /** Speed multiplier of one side: 1 + bonus x strength, never above {@link #SPEED_CAP}. */
    public static float speedMultiplier(float bonusSum, float strength) {
        return Math.min(SPEED_CAP, 1.0f + Math.max(0.0f, bonusSum) * Math.max(0.0f, strength));
    }

    /**
     * Applies the speed lever to the temperature LSO (and Cold Damping, if installed) already moved.
     *
     * @param before      body temperature before this step
     * @param current     body temperature after LSO's (damped) step
     * @param destination the target LSO is moving toward
     * @param mHeat       multiplier for steps that heat the body (warm armour)
     * @param mCold       multiplier for steps that cool the body (cool and metal armour)
     * @return the new body temperature: never past the destination, never against the step's direction
     */
    public static float adjustStep(float before, float current, float destination, float mHeat, float mCold) {
        float delta = current - before;
        if (delta > 0.0f) {
            if (before >= BODY_HOT_EDGE && mHeat > 1.0f) {
                float n = before + delta * mHeat;
                return Math.min(n, Math.max(destination, current));
            }
        } else if (delta < 0.0f) {
            if (before < BODY_COLD_EDGE && mCold > 1.0f) {
                float n = before + delta * mCold;
                return Math.max(n, Math.min(destination, current));
            }
        }
        return current;
    }
}
