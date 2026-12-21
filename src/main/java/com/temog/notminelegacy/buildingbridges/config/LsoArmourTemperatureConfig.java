package com.temog.notminelegacy.buildingbridges.config;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config of the Armour Temperature bridge (Legendary Survival Overhaul). File
 * {@code config/buildingbridges/lso-armour-temperature.toml}. No LSO or optional-mod imports, so the always-loaded
 * tooltip and table classes can read it. Self-contained (no UI-framework classes). Fail-open: before the spec loads the master switch reads ON and every
 * number reads its default, the two armour groups read OFF.
 */
public final class LsoArmourTemperatureConfig {
    public static final String FILE = "buildingbridges/lso-armour-temperature.toml";

    /** Dev/test hook: set true to switch the whole bridge off live (target shift and speed stop at the next recalculation;
     *  protection is an LSO item attribute and stops when the armour is next equipped). Never saved. */
    public static volatile boolean runtimeOff = false;

    /**
     * Self-test overrides, consulted BEFORE the config (never saved, empty in a normal install). The self-test must not use
     * {@code ConfigValue.set}: that rewrites the file and Forge's file watcher then reloads a stale copy over the test's values.
     * Keys: enabled, target_shift_enabled, speed_enabled, protection_multiplier, vanilla_metals, lso_shipped, mod:&lt;id&gt; (Boolean/Float).
     */
    public static final java.util.concurrent.ConcurrentHashMap<String, Object> TEST = new java.util.concurrent.ConcurrentHashMap<>();

    private static Boolean ovBool(String key) {
        Object o = TEST.get(key);
        return o instanceof Boolean b ? b : null;
    }

    private static Float ovNum(String key) {
        Object o = TEST.get(key);
        return o instanceof Number n ? n.floatValue() : null;
    }

    /** Mods that have a switch, in the order of the file. Other namespaces in the tables follow the master switch only. */
    public static final String[] MODS = {"aether", "deep_aether", "twilightforest", "thedunes", "ohnomoremeteors", "tconstruct",
            "create", "deeperdarker", "enlightened_end", "seadwellers", "farm_and_charm", "minecraft"};

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;
    public static final ForgeConfigSpec.DoubleValue PROTECTION_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue TARGET_SHIFT_ENABLED;
    public static final ForgeConfigSpec.DoubleValue WARM_PENALTY_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue COOL_PENALTY_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue COMFORT_HALF_WIDTH;
    public static final ForgeConfigSpec.DoubleValue RAMP_DEGREES;
    public static final ForgeConfigSpec.BooleanValue SPEED_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SPEED_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue DIAGNOSTICS_SHIFT_LOG;
    public static final ForgeConfigSpec.IntValue DIAGNOSTICS_SHIFT_LOG_INTERVAL;
    public static final ForgeConfigSpec.BooleanValue GROUP_VANILLA_METALS;
    public static final ForgeConfigSpec.BooleanValue GROUP_LSO_SHIPPED;
    private static final Map<String, ForgeConfigSpec.BooleanValue> MOD_SWITCHES = new LinkedHashMap<>();

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Armour Temperature: armour with no Legendary Survival Overhaul (LSO) data leans warm or cool.",
                "Warm armour protects in the cold but overheats faster in the heat; cool armour does the reverse.",
                "Nothing acts while the temperature is comfortable. Needs LSO.").push("master");
        MASTER_ENABLED = b.comment("Master switch for the whole bridge. When off, armour gives exactly what LSO's own data gives: no protection from this bridge, no target shift, no speed change.",
                "Protection is an LSO item attribute, so it changes when the armour is next equipped; the target shift and speed stop at the next temperature recalculation.")
                .define("enabled", true);
        b.pop();

        b.push("protection");
        PROTECTION_MULTIPLIER = b.comment("Scales the protection this bridge adds (cold resistance for warm sets, heat resistance for cool sets). 1.0 = the table, 0 = no protection from the bridge.",
                "LSO still limits protection to the gap to the neutral temperature, as for its own armour data.",
                "At 0 the lean's penalty goes too (the penalty is a third of the resistance the item gives). Protection is an item attribute: a change applies when the armour is next equipped.")
                .defineInRange("protection_multiplier", 1.0D, 0.0D, 2.0D);
        b.pop();

        b.push("penalty");
        TARGET_SHIFT_ENABLED = b.comment("The target shift: warm armour makes a hot target hotter, cool armour makes a cold target colder. Off = the armour only protects.")
                .define("target_shift_enabled", true);
        WARM_PENALTY_STRENGTH = b.comment("Scales the warm armour's shift in the heat. The whole outfit still never adds more than 2.0 degrees, even at 2.0 here.")
                .defineInRange("warm_penalty_strength", 1.0D, 0.0D, 2.0D);
        COOL_PENALTY_STRENGTH = b.comment("Scales the cool armour's shift in the cold. The whole outfit still never adds more than 2.0 degrees (1.0 from plain metals), even at 2.0 here.")
                .defineInRange("cool_penalty_strength", 1.0D, 0.0D, 2.0D);
        COMFORT_HALF_WIDTH = b.comment("The target shift only acts when the target is more than this many degrees from neutral (20). 5 = outside LSO's comfortable band 15..25.")
                .defineInRange("comfort_half_width", 5.0D, 0.0D, 10.0D);
        RAMP_DEGREES = b.comment("Degrees beyond the comfort edge over which the shift grows from nothing to its full value.")
                .defineInRange("ramp_degrees", 3.0D, 0.5D, 8.0D);
        b.pop();

        b.push("speed");
        SPEED_ENABLED = b.comment("The speed lever: body temperature moves faster toward the armour's bad side, only while it is already below 15 (cool armour) or at 25 and above (warm armour) and still moving that way.",
                "Recovery is never faster or slower. A full themed set is about x1.3, a full plain-metal set about x1.1.")
                .define("speed_enabled", true);
        SPEED_STRENGTH = b.comment("Scales the speed bonus. The multiplier never goes above 1.5, even at 2.0 here.")
                .defineInRange("speed_strength", 1.0D, 0.0D, 2.0D);
        b.pop();

        b.push("diagnostics");
        DIAGNOSTICS_SHIFT_LOG = b.comment("For playtests: log (at most once every 30 seconds) what the target shift saw and returned for a player wearing bridge armour:",
                "the target LSO produced, the warm and cool penalties of the outfit, and the shift added. Off by default so a server log is not filled with it.")
                .define("shift_log", false);
        DIAGNOSTICS_SHIFT_LOG_INTERVAL = b.comment("Seconds between two shift_log lines for the same player while the outfit stays the same. A line is also written once whenever the worn or held",
                "outfit changes. 0 = only on change. Only used while shift_log is on.")
                .defineInRange("shift_log_interval_seconds", 30, 0, 3600);
        b.pop();

        b.comment("One switch per mod whose armour is covered. A switch off removes both the protection and the lean of that mod's sets.",
                "The target shift and speed stop at the next temperature recalculation; the protection (an item attribute) stops when the armour is next equipped.").push("mods");
        for (String mod : MODS) {
            MOD_SWITCHES.put(mod, b.define(mod, true));
        }
        b.pop();

        b.comment("Armour LSO already has data for. Both are OFF until decided: with them on, these sets also get the lean (target shift and speed), with no extra protection.",
                "Changes apply at the next temperature recalculation (these sets get no protection from this bridge).").push("groups");
        GROUP_VANILLA_METALS = b.comment("Vanilla iron and diamond armour lean cool (a mild cold penalty, LSO's heat resistance stays).").define("vanilla_metals", false);
        GROUP_LSO_SHIPPED = b.comment("The other sets LSO ships data for: vanilla leather, golden and netherite, and LSO's own snow and desert sets.").define("lso_shipped", false);
        b.pop();
        SPEC = b.build();
    }

    private LsoArmourTemperatureConfig() {}

    /** Master switch, fail-open before the config is loaded, and the dev hook. */
    public static boolean on() {
        Boolean o = ovBool("enabled");
        return !runtimeOff && (o != null ? o : flag(SPEC, MASTER_ENABLED));
    }

    public static boolean targetShiftOn() {
        Boolean o = ovBool("target_shift_enabled");
        return o != null ? o : flag(SPEC, TARGET_SHIFT_ENABLED);
    }

    public static boolean shiftLogOn() {
        Boolean o = ovBool("shift_log");
        if (o != null) {
            return o;
        }
        return flag(SPEC, DIAGNOSTICS_SHIFT_LOG, false);
    }

    /** Seconds between shift_log lines per player (default 30; 0 = only on change). */
    public static int shiftLogIntervalSeconds() {
        Float o = ovNum("shift_log_interval_seconds");
        if (o != null) {
            return Math.round(o);
        }
        try {
            return SPEC != null && SPEC.isLoaded() ? DIAGNOSTICS_SHIFT_LOG_INTERVAL.get() : DIAGNOSTICS_SHIFT_LOG_INTERVAL.getDefault();
        } catch (RuntimeException ex) {
            return DIAGNOSTICS_SHIFT_LOG_INTERVAL.getDefault();
        }
    }

    public static boolean speedOn() {
        Boolean o = ovBool("speed_enabled");
        return o != null ? o : flag(SPEC, SPEED_ENABLED);
    }

    public static boolean modOn(String mod) {
        Boolean o = ovBool("mod:" + mod);
        if (o != null) {
            return o;
        }
        ForgeConfigSpec.BooleanValue v = MOD_SWITCHES.get(mod);
        return v == null || flag(SPEC, v);
    }

    /** Group switches read OFF (their default) until the config is loaded. */
    public static boolean groupOn(String group) {
        Boolean o = ovBool(group);
        if (o != null) {
            return o;
        }
        if ("vanilla_metals".equals(group)) {
            return flag(SPEC, GROUP_VANILLA_METALS, false);
        }
        if ("lso_shipped".equals(group)) {
            return flag(SPEC, GROUP_LSO_SHIPPED, false);
        }
        return false;
    }

    public static float protectionMultiplier() {
        Float o = ovNum("protection_multiplier");
        return o != null ? o : num(PROTECTION_MULTIPLIER);
    }

    public static float warmStrength() {
        return num(WARM_PENALTY_STRENGTH);
    }

    public static float coolStrength() {
        return num(COOL_PENALTY_STRENGTH);
    }

    public static float comfortHalfWidth() {
        return num(COMFORT_HALF_WIDTH);
    }

    public static float rampDegrees() {
        return num(RAMP_DEGREES);
    }

    public static float speedStrength() {
        return num(SPEED_STRENGTH);
    }

    /** Fail-open read of a boolean switch: the default (or {@code whenNotLoaded}) until the spec is loaded. */
    private static boolean flag(ForgeConfigSpec spec, ForgeConfigSpec.BooleanValue v) {
        return flag(spec, v, true);
    }

    private static boolean flag(ForgeConfigSpec spec, ForgeConfigSpec.BooleanValue v, boolean whenNotLoaded) {
        try {
            return spec != null && spec.isLoaded() ? v.get() : whenNotLoaded;
        } catch (RuntimeException ex) {
            return whenNotLoaded;
        }
    }

    private static float num(ForgeConfigSpec.DoubleValue v) {
        try {
            double d = SPEC.isLoaded() ? v.get() : v.getDefault();
            return (float) d;
        } catch (RuntimeException ex) {
            return v.getDefault().floatValue();
        }
    }
}
