package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config of the Tinkers temperature bridge, file {@code config/buildingbridges/lso-tinkers-temperature.toml}. No Tinkers, LSO or TTC imports
 * (the always-loadable gear and event classes read it), fail-open to the defaults before the spec loads. Every number of the design is a key here, none is a
 * constant, so the owner can tune them. Registered only when LSO, Tinkers' Construct and Tinkers Temog Core are all present.
 */
public final class TinkersTemperatureConfig {
    public static final String FILE = "buildingbridges/lso-tinkers-temperature.toml";
    public static final ForgeConfigSpec SPEC;

    private static final ForgeConfigSpec.BooleanValue ENABLED;
    private static final ForgeConfigSpec.BooleanValue COOLING_ENABLED;
    private static final ForgeConfigSpec.BooleanValue WARMTH_ENABLED;
    private static final ForgeConfigSpec.DoubleValue GOOD_FULL_SET;
    private static final ForgeConfigSpec.DoubleValue BAD_FULL_SET;
    private static final ForgeConfigSpec.DoubleValue HELD_FRACTION;
    private static final ForgeConfigSpec.DoubleValue GOOD_CAP;
    private static final ForgeConfigSpec.DoubleValue BAD_CAP;
    private static final ForgeConfigSpec.BooleanValue TRAIT_REPLACES_TABLE;
    private static final ForgeConfigSpec.BooleanValue HEAT_ENABLED;
    private static final ForgeConfigSpec.BooleanValue FROST_ENABLED;
    private static final ForgeConfigSpec.BooleanValue TEMPERATURE_ENABLED;
    private static final ForgeConfigSpec.DoubleValue SHIELD_PER_PIECE;
    private static final ForgeConfigSpec.DoubleValue HELD_SHIELD;
    private static final ForgeConfigSpec.BooleanValue FROST_BLOCKS_FREEZE;
    private static final ForgeConfigSpec.DoubleValue PULL_ARMOUR;
    private static final ForgeConfigSpec.DoubleValue PULL_TOOL;

    /** Self-test overrides, consulted before the config (never saved, empty in a normal install): boolean or number by key name. */
    public static final java.util.concurrent.ConcurrentHashMap<String, Object> TEST = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Tinkers temperature modifiers: material traits Cooling and Warmth, upgrades Heat, Frost and Temperature Immunity (Tinkers Temog Core) acting on",
                "Legendary Survival Overhaul. Needs LSO, Tinkers' Construct and Tinkers Temog Core. They work on gear that is WORN or HELD, never from the inventory.").push("master");
        ENABLED = b.comment("Master switch. Off = none of the modifiers does anything (they stay on the gear).").define("enabled", true);
        b.pop();

        b.comment("Cooling / Warmth are traits of materials. A piece counts once however many of its parts carry the trait.").push("traits");
        COOLING_ENABLED = b.comment("Cooling: a full set lowers a hot target by 'good_full_set' (never below the neutral 20) but cools a cold one by 'bad_full_set' more.").define("cooling_enabled", true);
        WARMTH_ENABLED = b.comment("Warmth: a full set raises a cold target by 'good_full_set' (never above 20) but heats a hot one by 'bad_full_set' more.").define("warmth_enabled", true);
        GOOD_FULL_SET = b.comment("Degrees a full set moves the target toward the middle on its good side. Pieces count helmet 0.25, chestplate 0.375, leggings 0.25, boots 0.125.")
                .defineInRange("good_full_set", 3.0D, 0.0D, 8.0D);
        BAD_FULL_SET = b.comment("Degrees a full set moves the target the wrong way on its bad side (outside the comfortable band). Counts inside the Armour Temperature whole-outfit caps (2.0 warm; cold 2.0 with 1.0 from plain metals).")
                .defineInRange("bad_full_set", 1.0D, 0.0D, 4.0D);
        BAD_CAP = b.comment("Most degrees of bad side that worn armour and a held item can give together (a full set plus a held tool would otherwise be 1.25). Raise it together with 'bad_full_set'.")
                .defineInRange("bad_cap", 1.0D, 0.0D, 4.0D);
        HELD_FRACTION = b.comment("What a held tool or staff counts compared with a full set (the better hand only, not both).").defineInRange("held_fraction", 0.25D, 0.0D, 1.0D);
        GOOD_CAP = b.comment("Most degrees of good side armour and a held item can give together.").defineInRange("good_cap", 3.5D, 0.0D, 10.0D);
        TRAIT_REPLACES_TABLE = b.comment("A Tinkers armour piece carrying Cooling or Warmth uses these numbers and drops what the Armour Temperature table would add for that piece",
                "(its protection, penalty and speed). LSO's own data and coats on the piece stay.").define("trait_replaces_table_lean", true);
        b.pop();

        b.comment("Heat / Frost / Temperature Immunity are anvil upgrades. They block a share of the temperature DAMAGE; the temperature, LSO's effects and overlays are still felt and shown.").push("shields");
        HEAT_ENABLED = b.comment("Heat Immunity: blocks LSO hyperthermia damage only (not fire, lava or burning).").define("heat_immunity_enabled", true);
        FROST_ENABLED = b.comment("Frost Immunity: blocks LSO hypothermia damage (also dealt by Building Bridges' Freezing bridge) and vanilla freeze damage if 'frost_blocks_freeze' is on.").define("frost_immunity_enabled", true);
        TEMPERATURE_ENABLED = b.comment("Temperature Immunity: both of the above, plus the body pull below.").define("temperature_immunity_enabled", true);
        SHIELD_PER_PIECE = b.comment("Share of that damage each worn piece blocks (four pieces at 0.25 = a full set cannot die from it).").defineInRange("shield_per_piece", 0.25D, 0.0D, 1.0D);
        HELD_SHIELD = b.comment("Share a held tool or staff blocks on its own (the bigger of worn and held counts, no sum).").defineInRange("held_shield", 1.0D, 0.0D, 1.0D);
        FROST_BLOCKS_FREEZE = b.comment("Frost (and Temperature) Immunity also block vanilla minecraft:freeze damage (powder snow).").define("frost_blocks_freeze", true);
        b.pop();

        b.comment("Temperature Immunity also pulls the body temperature back toward the middle (20) once per temperature recalculation, after Cold Damping and the armour speed lever.").push("pull");
        PULL_ARMOUR = b.comment("Share of the distance to 20 closed per recalculation by a full worn set (pieces/4 of it with fewer pieces).").defineInRange("pull_armour", 0.20D, 0.0D, 1.0D);
        PULL_TOOL = b.comment("Share closed per recalculation by a held tool or staff with Temperature Immunity (the bigger of the two counts, no sum).").defineInRange("pull_tool", 0.30D, 0.0D, 1.0D);
        b.pop();
        SPEC = b.build();
    }

    private TinkersTemperatureConfig() {}

    private static boolean flag(String testKey, ForgeConfigSpec.BooleanValue v) {
        Object o = TEST.get(testKey);
        if (o instanceof Boolean t) {
            return t;
        }
        try {
            return SPEC.isLoaded() ? v.get() : v.getDefault();
        } catch (RuntimeException ex) {
            return v.getDefault();
        }
    }

    private static float num(String testKey, ForgeConfigSpec.DoubleValue v) {
        Object o = TEST.get(testKey);
        if (o instanceof Number t) {
            return t.floatValue();
        }
        try {
            double d = SPEC.isLoaded() ? v.get() : v.getDefault();
            return (float) d;
        } catch (RuntimeException ex) {
            return v.getDefault().floatValue();
        }
    }

    public static boolean on() { return flag("enabled", ENABLED); }
    public static boolean coolingOn() { return on() && flag("cooling_enabled", COOLING_ENABLED); }
    public static boolean warmthOn() { return on() && flag("warmth_enabled", WARMTH_ENABLED); }
    public static float goodFullSet() { return num("good_full_set", GOOD_FULL_SET); }
    public static float badFullSet() { return num("bad_full_set", BAD_FULL_SET); }
    public static float heldFraction() { return num("held_fraction", HELD_FRACTION); }
    public static float goodCap() { return num("good_cap", GOOD_CAP); }
    public static float badCap() { return num("bad_cap", BAD_CAP); }
    public static boolean traitReplacesTable() { return flag("trait_replaces_table_lean", TRAIT_REPLACES_TABLE); }
    public static boolean heatOn() { return on() && flag("heat_immunity_enabled", HEAT_ENABLED); }
    public static boolean frostOn() { return on() && flag("frost_immunity_enabled", FROST_ENABLED); }
    public static boolean temperatureOn() { return on() && flag("temperature_immunity_enabled", TEMPERATURE_ENABLED); }
    public static float shieldPerPiece() { return num("shield_per_piece", SHIELD_PER_PIECE); }
    public static float heldShield() { return num("held_shield", HELD_SHIELD); }
    public static boolean frostBlocksFreeze() { return flag("frost_blocks_freeze", FROST_BLOCKS_FREEZE); }
    public static float pullArmour() { return num("pull_armour", PULL_ARMOUR); }
    public static float pullTool() { return num("pull_tool", PULL_TOOL); }
}
