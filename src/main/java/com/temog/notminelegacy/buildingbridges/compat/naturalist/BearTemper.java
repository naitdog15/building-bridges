package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.ChatFormatting;

/**
 * Canonical temper levels for the Naturalist Bear.
 *
 * Wild range: 1–5.   Tamed range: 1–3 (hard-capped by mixin).
 *
 * Level | Wild name  | Tamed name | Notes
 * ------+------------+------------+-----------------------------------------------
 *   1   | Gentle     | Docile     | Timid, flees bees, won't raid hives
 *   2   | Calm       | Loyal      | Flees bees, will raid hives, semi-controllable mount
 *   3   | Neutral    | Stubborn   | Bold — holds ground vs bees, raids hives; tamed: no riding
 *   4   | Hostile    | —          | Wild-only; requires tribute to soften back to 3
 *   5   | Protective | —          | Wild-only; near cubs (unlocked) or cub death (locked)
 *       | / Enraged  |            | Locked state = permanent rage with 3-day grief timer
 *
 * Use {@link #fromValue(int)} to get the enum from a raw synced temper int.
 * Use {@link #isAtLeast(BearTemper)} for threshold guards so goal code stays readable.
 */
public enum BearTemper {

    GENTLE (1),
    CALM   (2),
    NEUTRAL(3),
    HOSTILE(4),
    FERAL  (5);

    /** Raw synced int stored in {@code EntityDataAccessor}. */
    public final int value;

    BearTemper(int value) {
        this.value = value;
    }

    // ------------------------------------------------------------------ //

    /** Maps a raw synced temper int to the enum; defaults to GENTLE for 0 / unknown. */
    public static BearTemper fromValue(int value) {
        return switch (value) {
            case 2 -> CALM;
            case 3 -> NEUTRAL;
            case 4 -> HOSTILE;
            case 5 -> FERAL;
            default -> GENTLE;
        };
    }

    /** True when this temper is at or above {@code threshold}. */
    public boolean isAtLeast(BearTemper threshold) {
        return this.value >= threshold.value;
    }

    /** True when this temper is strictly below {@code threshold}. */
    public boolean isBelow(BearTemper threshold) {
        return this.value < threshold.value;
    }

    // ------------------------------------------------------------------ //
    //  Display labels (used by Jade)                                       //
    // ------------------------------------------------------------------ //

    /**
     * Human-readable label for a WILD bear.
     *
     * @param temperLocked true when {@code TEMPER_LOCKED} is set (permanent Enraged state).
     *                     Only meaningful for {@link #FERAL}; ignored for all other levels.
     */
    public String wildLabel(boolean temperLocked) {
        return switch (this) {
            case GENTLE  -> "Gentle";
            case CALM    -> "Calm";
            case NEUTRAL -> "Reserved";
            case HOSTILE -> "Hostile";
            // FERAL (5): locked = killed a cub, 3-day grief timer, hostile to players.
            //            unlocked = protecting cubs nearby; rages only while attacking.
            case FERAL   -> temperLocked ? "Enraged" : "Protective";
        };
    }

    /**
     * Human-readable label for a TAMED bear (temper capped at {@link #NEUTRAL}).
     * HOSTILE and FERAL should never appear on tamed bears, but fall through to
     * "Stubborn" as a safe default rather than crashing.
     */
    public String tamedLabel() {
        return switch (this) {
            case GENTLE -> "Docile";
            case CALM   -> "Loyal";
            default     -> "Stubborn";
        };
    }

    /** Jade label colour for a wild bear. */
    public ChatFormatting wildColor(boolean temperLocked) {
        return switch (this) {
            case GENTLE  -> ChatFormatting.GREEN;
            case CALM    -> ChatFormatting.GREEN;
            case NEUTRAL -> ChatFormatting.YELLOW;
            case HOSTILE -> ChatFormatting.RED;
            case FERAL   -> temperLocked ? ChatFormatting.DARK_RED : ChatFormatting.RED;
        };
    }

    /** Jade label colour for a tamed bear. */
    public ChatFormatting tamedColor() {
        return switch (this) {
            case GENTLE -> ChatFormatting.GREEN;
            case CALM   -> ChatFormatting.GREEN;
            default     -> ChatFormatting.YELLOW;
        };
    }
}
