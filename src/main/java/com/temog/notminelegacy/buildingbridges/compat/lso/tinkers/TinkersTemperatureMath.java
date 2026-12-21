package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

/**
 * Pure arithmetic of the Tinkers temperature bridge (no Minecraft, Tinkers or LSO types: a plain-Java check runs it).
 *
 * <p>Cooling / warmth (material traits): per worn piece the weight is LSO's slot share (head .25, chest .375, legs .25, feet .125); a held tool or
 * staff counts {@code heldFraction} (0.25) of a set (the better hand, not both). The GOOD side moves a hot target down (cooling) or a cold one up
 * (warmth) by {@code goodFullSet x weight}, capped at {@code goodCap} for armour and held item together, never past 20. The BAD side is
 * {@code badFullSet x weight} the wrong way, outside the comfort band, inside the armour bridge's whole-outfit caps.
 *
 * <p>Heat / frost / temperature immunity (upgrades): they block a share of the temperature DAMAGE (never the temperature or LSO's effects):
 * {@code shieldPerPiece} per worn piece carrying it, {@code heldShield} for a held tool or staff, capped at 1.
 */
public final class TinkersTemperatureMath {
    private TinkersTemperatureMath() {}

    public static final float NEUTRAL = 20.0f;

    /** Weight of a trait over the worn pieces (sum of slot shares of the pieces that have it) plus the held item. Uncapped. */
    public static float weight(float wornShares, boolean held, float heldFraction) {
        return Math.max(0.0f, wornShares) + (held ? Math.max(0.0f, heldFraction) : 0.0f);
    }

    /** Good side degrees for a weight: goodFullSet x weight, capped. */
    public static float good(float weight, float goodFullSet, float goodCap) {
        return Math.min(Math.max(0.0f, goodCap), Math.max(0.0f, goodFullSet) * Math.max(0.0f, weight));
    }

    /** Bad side raw degrees for a weight, never more than {@code badCap} (a full set plus a held item has weight 1.25). */
    public static float bad(float weight, float badFullSet, float badCap) {
        return Math.min(Math.max(0.0f, badCap), Math.max(0.0f, badFullSet) * Math.max(0.0f, weight));
    }

    /** Fraction of a damage hit blocked: shieldPerPiece x worn pieces, or heldShield for a held item, whichever is bigger, capped at 1. Never negative. */
    public static float shield(int wornPieces, boolean held, float shieldPerPiece, float heldShield) {
        float worn = Math.max(0, wornPieces) * Math.max(0.0f, shieldPerPiece);
        float h = held ? Math.max(0.0f, heldShield) : 0.0f;
        return Math.min(1.0f, Math.max(worn, h));
    }

    /** Damage left after a block fraction (never below 0). */
    public static float afterShield(float damage, float fraction) {
        return Math.max(0.0f, damage) * (1.0f - Math.min(1.0f, Math.max(0.0f, fraction)));
    }

    /** E's pull per recalculation: the held tool's value if a held tool carries it, else armour's value x pieces/4; the larger wins, no sum. */
    public static float pull(int wornPieces, boolean held, float pullArmour, float pullTool) {
        float armour = Math.max(0.0f, pullArmour) * Math.min(4, Math.max(0, wornPieces)) / 4.0f;
        float tool = held ? Math.max(0.0f, pullTool) : 0.0f;
        return Math.min(1.0f, Math.max(armour, tool));
    }

    /** Applies the pull to a body temperature: toward 20, never past it. */
    public static float applyPull(float body, float k) {
        if (k <= 0.0f || body == NEUTRAL) {
            return body;
        }
        float next = body + (NEUTRAL - body) * Math.min(1.0f, k);
        return body < NEUTRAL ? Math.min(next, NEUTRAL) : Math.max(next, NEUTRAL);
    }
}
