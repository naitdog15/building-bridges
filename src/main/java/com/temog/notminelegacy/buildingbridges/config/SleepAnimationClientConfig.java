package com.temog.notminelegacy.buildingbridges.config;

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.ForgeConfigSpec;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge CLIENT config for the Critters and Companions sleep animations (per-player preferences,
 * never synced). Stored in {@code config/buildingbridges/critters-and-companions-sleep-animations-client.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>This is a plain config class: it imports no {@code net.minecraft.client.*} and no GeckoLib
 * class, so it can be referenced from client code but is loadable anywhere. Every accessor is
 * runtime-safe: reading before the config has loaded returns the default and never throws.
 */
public final class SleepAnimationClientConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    private SleepAnimationClientConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /** [sleep.animation] master switch of the custom sleep animations. */
    public static final ForgeConfigSpec.BooleanValue ANIM_ENABLED;
    /** [sleep.animation] prefer the mob's own sleeping clip where one exists. */
    public static final ForgeConfigSpec.BooleanValue USE_NATIVE_CLIPS;
    public static final ForgeConfigSpec.DoubleValue SPEED_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue ENTER_EXIT_TRANSITIONS;
    public static final ForgeConfigSpec.DoubleValue BREATHING_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue CLOSED_EYES;
    /** [sleep.animation] baby sleep clips (only effective once a baby sleep animation file exists). */
    public static final ForgeConfigSpec.BooleanValue BABY_CLIPS;

    /** Valid per-mob variants besides {@code auto} and {@code native}. */
    private static final Map<String, List<String>> VARIANTS;

    static {
        Map<String, List<String>> variants = new LinkedHashMap<>();
        variants.put("ferret", List.of("curl", "sprawl"));
        variants.put("red_panda", List.of("curl", "loaf"));
        variants.put("otter", List.of("float", "curl", "belly_up"));
        variants.put("shima_enaga", List.of("tuck", "puff"));
        variants.put("snail", List.of("retract"));
        VARIANTS = java.util.Collections.unmodifiableMap(variants);
    }

    private static final Map<String, ForgeConfigSpec.ConfigValue<String>> VARIANT_VALUES;

    /** Mobs whose invalid value has already been warned about (one WARN per mob and bad value). */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    static {
        BUILDER.comment("Sleep animations of Critters and Companions mobs (CLIENT preferences, not synced).",
                "Adults use these always. Babies use them while Added Sugar is installed and its Tiny Takeover baby pack is active (see babyClips);",
                "otherwise they keep CAC's own pose (vanilla CAC baby behaviour).").push("sleep").push("animation");

        ANIM_ENABLED = BUILDER
                .comment("Master switch for the custom sleep animations. false = mobs keep their normal pose",
                        "while asleep (the game's own sleeping pose, where the mob has one, is not affected).",
                        "true = default.")
                .define("animEnabled", true);

        USE_NATIVE_CLIPS = BUILDER
                .comment("Where a mob already has its own sleeping clip (ferret, red panda), play that clip instead",
                        "of the Building Bridges one for every variant set to auto. false = default.")
                .define("useNativeClips", false);

        SPEED_MULTIPLIER = BUILDER
                .comment("Playback speed of the sleep animations (1.0 = authored speed, 2.0 = twice as fast).",
                        "Range 0.25..3, default 1.0.")
                .defineInRange("speedMultiplier", 1.0D, 0.25D, 3.0D);

        ENTER_EXIT_TRANSITIONS = BUILDER
                .comment("Play the one-shot lie-down clip when a mob falls asleep and the get-up clip when it wakes.",
                        "false = jump straight into / out of the sleeping loop. true = default.")
                .define("enterExitTransitions", true);

        BREATHING_INTENSITY = BUILDER
                .comment("How strongly the sleeping mob's body rises and falls with its breathing.",
                        "0 = no breathing motion, 1.0 = authored, 2.0 = exaggerated. Range 0..2, default 1.0.")
                .defineInRange("breathingIntensity", 1.0D, 0.0D, 2.0D);

        CLOSED_EYES = BUILDER
                .comment("Draws the eyelid overlay (closed eyes) while a mob is asleep. Only applies where an overlay",
                        "texture exists (adult ferret, otter and shima enaga, and the babies of ferret, otter, red panda",
                        "and shima enaga; baby overlays need Added Sugar's Tiny Takeover baby pack; the adult red panda uses",
                        "CAC's own sleeping texture and the snail has none);",
                        "it has no effect where no overlay file exists.",
                        "Also needs animEnabled. true = default.")
                .define("closedEyes", true);

        BABY_CLIPS = BUILDER
                .comment("Let sleeping BABY mobs play the Building Bridges sleep clips (ferret, otter, red panda, shima",
                        "enaga, snail; authored for the Tiny Takeover baby models). Only takes effect while Added Sugar is",
                        "installed and its Tiny Takeover baby pack is active and a baby sleep file exists (baby_<mob>_sleep); otherwise babies keep CAC's",
                        "own animation whatever this is set to. Also needs animEnabled. true = default.")
                .define("babyClips", true);

        Map<String, ForgeConfigSpec.ConfigValue<String>> values = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : VARIANTS.entrySet()) {
            String mob = e.getKey();
            values.put(mob, BUILDER
                    .comment("Sleep pose of the " + mob + ". Allowed values: auto, native, "
                                    + String.join(", ", e.getValue()) + ".",
                            "auto = the best pose for the situation. native = the mob's own clip (the mob decides).",
                            "An invalid value is treated as auto. Default auto.")
                    .define(mob + "Variant", "auto"));
        }
        VARIANT_VALUES = java.util.Collections.unmodifiableMap(values);

        BUILDER.pop(2);

        SPEC = BUILDER.build();
    }

    /** Custom sleep animations on. Default true. */
    public static boolean animEnabled() {
        try {
            return ANIM_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Prefer the mob's native sleeping clip where it has one. Default false. */
    public static boolean useNativeClips() {
        try {
            return USE_NATIVE_CLIPS.get();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Playback speed multiplier, clamped 0.25..3, default 1.0. */
    public static double speedMultiplier() {
        try {
            return clamp(SPEED_MULTIPLIER.get(), 0.25D, 3.0D, 1.0D);
        } catch (Throwable t) {
            return 1.0D;
        }
    }

    /** Play the enter/exit one-shot clips. Default true. */
    public static boolean enterExitTransitions() {
        try {
            return ENTER_EXIT_TRANSITIONS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Breathing motion strength, clamped 0..2, default 1.0. */
    public static double breathingIntensity() {
        try {
            return clamp(BREATHING_INTENSITY.get(), 0.0D, 2.0D, 1.0D);
        } catch (Throwable t) {
            return 1.0D;
        }
    }

    /** Draw the closed-eyes overlay while a mob is asleep. Default true. */
    public static boolean closedEyes() {
        try {
            return CLOSED_EYES.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Baby mobs may play the BB sleep clips where a baby sleep file exists. Default true. */
    public static boolean babyClips() {
        try {
            return BABY_CLIPS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Configured sleep variant for a mob key ({@code ferret, red_panda, otter, shima_enaga, snail}):
     * {@code "auto"}, {@code "native"} or one of that mob's variants. Unknown mob, unset or invalid
     * value gives {@code "auto"} (an invalid value logs one WARN). Never throws, never null.
     */
    public static String variant(String mob) {
        ForgeConfigSpec.ConfigValue<String> cv = mob == null ? null : VARIANT_VALUES.get(mob);
        if (cv == null) {
            return "auto";
        }
        String raw;
        try {
            raw = cv.get();
        } catch (Throwable t) {
            return "auto";
        }
        if (raw == null) {
            return "auto";
        }
        String v = raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (v.equals("auto") || v.equals("native") || VARIANTS.get(mob).contains(v)) {
            return v;
        }
        if (WARNED.add(mob + "=" + raw)) {
            LOGGER.warn("[BuildingBridges] sleep animation variant '{}' for {} is not valid (allowed: auto, native, {}); using auto",
                    raw, mob, String.join(", ", VARIANTS.get(mob)));
        }
        return "auto";
    }

    private static double clamp(Double value, double lo, double hi, double fallback) {
        if (value == null || value.isNaN()) {
            return fallback;
        }
        return Math.max(lo, Math.min(hi, value));
    }
}
