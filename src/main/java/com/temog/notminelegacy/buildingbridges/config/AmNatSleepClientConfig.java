package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge CLIENT config for the sleep look of the mobs Building Bridges puts to sleep itself: wave B1 Naturalist deer and
 * lizard (their own unused Naturalist rest/sleep clip) and wave B2 Alex's Mobs raccoon and tasmanian devil (a hand-made
 * pose, {@code client.sleep.AmSleepPoses}), plus the closed-eyes overlay of all four. Per-player
 * preferences, never synced. Stored in
 * {@code config/buildingbridges/alex-mobs-&-naturalist-sleep-animations-client.toml}.
 *
 * <p>A separate file from {@link SleepAnimationClientConfig} on purpose (same reasoning as the server-side
 * {@link AmNatSleepConfig}): that file is named after the Critters and Companions mod set and its knobs drive the
 * CAC clips, which stay untouched. Plain config class: no {@code net.minecraft.client} or GeckoLib import, every
 * accessor is runtime-safe (default before load, never throws).
 */
public final class AmNatSleepClientConfig {

    private AmNatSleepClientConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ANIM_ENABLED;
    public static final ForgeConfigSpec.BooleanValue USE_NATIVE_CLIPS_FOR_NAT_SLEEPERS;
    public static final ForgeConfigSpec.BooleanValue CLOSED_EYES;
    public static final ForgeConfigSpec.IntValue LIE_DOWN_TICKS;
    // --- wave 2 Naturalist (boar, hippo): Building Bridges' own sleep clips ---
    public static final ForgeConfigSpec.BooleanValue USE_BB_CLIPS_FOR_NAT_SLEEPERS;
    // --- wave 3b/3c Naturalist (alligator): per-mob toggle of its BB clips ---
    public static final ForgeConfigSpec.BooleanValue ALLIGATOR_POSE;
    // --- wave 3d Naturalist (giraffe): per-mob toggle of its BB clips ---
    public static final ForgeConfigSpec.BooleanValue GIRAFFE_POSE;
    public static final ForgeConfigSpec.BooleanValue AM_POSE_ENABLED;
    public static final ForgeConfigSpec.BooleanValue RACCOON_POSE;
    public static final ForgeConfigSpec.BooleanValue TASMANIAN_DEVIL_POSE;
    // --- wave 2 Alex's Mobs: per-mob BB sleep pose toggles (client.sleep.AmSleepPoses) ---
    public static final ForgeConfigSpec.BooleanValue GORILLA_POSE;
    public static final ForgeConfigSpec.BooleanValue CAPUCHIN_MONKEY_POSE;
    public static final ForgeConfigSpec.BooleanValue KANGAROO_POSE;
    public static final ForgeConfigSpec.BooleanValue SUGAR_GLIDER_POSE;
    public static final ForgeConfigSpec.BooleanValue SKUNK_POSE;
    public static final ForgeConfigSpec.BooleanValue MANED_WOLF_POSE;
    public static final ForgeConfigSpec.BooleanValue SEAL_POSE;
    public static final ForgeConfigSpec.BooleanValue WARPED_TOAD_POSE;
    // --- wave 3a Alex's Mobs: per-mob BB sleep pose toggles ---
    public static final ForgeConfigSpec.BooleanValue BISON_POSE;
    public static final ForgeConfigSpec.BooleanValue GAZELLE_POSE;
    public static final ForgeConfigSpec.BooleanValue TUSKLIN_POSE;
    public static final ForgeConfigSpec.BooleanValue ANTEATER_POSE;
    public static final ForgeConfigSpec.BooleanValue GELADA_MONKEY_POSE;
    public static final ForgeConfigSpec.BooleanValue PLATYPUS_POSE;
    // --- wave 3b/3c Alex's Mobs: per-mob BB sleep pose toggles (the orca has no pose: it floats level and still) ---
    public static final ForgeConfigSpec.BooleanValue KOMODO_DRAGON_POSE;
    public static final ForgeConfigSpec.BooleanValue EMU_POSE;
    public static final ForgeConfigSpec.BooleanValue SHOEBILL_POSE;
    public static final ForgeConfigSpec.BooleanValue ANACONDA_POSE;
    public static final ForgeConfigSpec.BooleanValue CROCODILE_POSE;
    public static final ForgeConfigSpec.BooleanValue CAIMAN_POSE;
    public static final ForgeConfigSpec.IntValue AM_POSE_TICKS;

    static {
        BUILDER.comment("Sleep look of the Naturalist deer and lizard and the Alex's Mobs raccoon and tasmanian devil (CLIENT",
                "preferences, not synced). Building Bridges puts these mobs to sleep (server setting in",
                "alex-mobs-&-naturalist-sleep.toml); this file only changes how a sleeping one looks on your screen.")
                .push("sleep").push("animation");

        ANIM_ENABLED = BUILDER
                .comment("Master switch for the sleep look of these mobs (pose and closed eyes). false = a sleeping deer,",
                        "lizard, raccoon or tasmanian devil looks awake (it still lies still and makes its sleep sounds).",
                        "true = default.")
                .define("animEnabled", true);

        USE_NATIVE_CLIPS_FOR_NAT_SLEEPERS = BUILDER
                .comment("Play Naturalist's own (otherwise unused) rest clip on a sleeping deer and its sleep clip on a sleeping",
                        "lizard (wave 2: and its sit clip on a sleeping duck). false = no sleep pose (the deer and duck",
                        "stand, the lizard shows its sit pose). Baby deer and ducklings never use",
                        "the clip. Also needs animEnabled. true = default.")
                .define("useNativeClipsForNatSleepers", true);

        CLOSED_EYES = BUILDER
                .comment("Draw the eyelid overlay (closed eyes) on a sleeping deer, lizard, raccoon or tasmanian devil. Only",
                        "where an overlay texture exists; no effect otherwise. A sleeping raccoon also hides its glowing night",
                        "eyes while this is on. Also needs animEnabled. true = default.")
                .define("closedEyes", true);

        LIE_DOWN_TICKS = BUILDER
                .comment("How many ticks the mob takes to blend into its sleep pose (20 ticks = 1 second). Getting up uses",
                        "Naturalist's own blend (deer 5 ticks, lizard instant). Range 0..40, default 10.")
                .defineInRange("lieDownTicks", 10, 0, 40);

        // --- wave 2 Naturalist (boar, hippo) ---
        USE_BB_CLIPS_FOR_NAT_SLEEPERS = BUILDER
                .comment("Play Building Bridges' own lie-down, sleep and get-up clips on a sleeping Naturalist boar or hippo",
                        "(Naturalist has no sleep clip for them). false = no sleep pose (they stand still with closed eyes).",
                        "Babies never use the clips. Also needs animEnabled. The duck uses Naturalist's own sit clip, see",
                        "useNativeClipsForNatSleepers. true = default.")
                .define("useBbClipsForNatSleepers", true);

        // --- wave 3b/3c Naturalist (alligator) ---
        ALLIGATOR_POSE = BUILDER
                .comment("Sleep pose for the Naturalist alligator (belly flat on the ground, legs folded back along the body,",
                        "tail curved, chin resting on the ground; Building Bridges' own clips). Also needs animEnabled and",
                        "useBbClipsForNatSleepers. false = it stays standing with closed eyes. true = default.")
                .define("alligatorPose", true);

        // --- wave 3d Naturalist (giraffe) ---
        GIRAFFE_POSE = BUILDER
                .comment("Sleep pose for the Naturalist giraffe (lying down with the legs folded, the neck turned back and laid",
                        "along the body, head resting over the hip; Building Bridges' own clips). Also needs animEnabled and",
                        "useBbClipsForNatSleepers. false = it stays standing with closed eyes. true = default.")
                .define("giraffePose", true);

        AM_POSE_ENABLED = BUILDER
                .comment("Curl a sleeping Alex's Mobs raccoon or tasmanian devil into its Building Bridges sleep pose (lying",
                        "down, head turned and tucked onto the tail or forepaws, tail laid along the flank). false = it stands",
                        "still with closed eyes. Also needs animEnabled. true = default.")
                .define("amPoseEnabled", true);

        RACCOON_POSE = BUILDER
                .comment("Sleep pose for the raccoon. Also needs amPoseEnabled. true = default.")
                .define("raccoonPose", true);

        TASMANIAN_DEVIL_POSE = BUILDER
                .comment("Sleep pose for the tasmanian devil. Also needs amPoseEnabled. true = default.")
                .define("tasmanianDevilPose", true);

        // --- wave 2 Alex's Mobs ---
        GORILLA_POSE = BUILDER
                .comment("Sleep pose for the gorilla (lying on its belly, head down between the forearms). Also needs",
                        "amPoseEnabled. true = default.")
                .define("gorillaPose", true);

        CAPUCHIN_MONKEY_POSE = BUILDER
                .comment("Sleep pose for the capuchin monkey (curled up, tail round the flank to the face). Also needs",
                        "amPoseEnabled. true = default.")
                .define("capuchinMonkeyPose", true);

        KANGAROO_POSE = BUILDER
                .comment("Sleep pose for the kangaroo (lying on its side, legs stretched out, head on the ground). Also needs",
                        "amPoseEnabled. true = default.")
                .define("kangarooPose", true);

        SUGAR_GLIDER_POSE = BUILDER
                .comment("Sleep pose for the sugar glider (flat and tucked, tail round to the face). Also needs amPoseEnabled.",
                        "true = default.")
                .define("sugarGliderPose", true);

        SKUNK_POSE = BUILDER
                .comment("Sleep pose for the skunk (belly down, tail laid forward over the back and head). Also needs",
                        "amPoseEnabled. true = default.")
                .define("skunkPose", true);

        MANED_WOLF_POSE = BUILDER
                .comment("Sleep pose for the maned wolf (curled up, head on the forepaws, tail along the flank). Also needs",
                        "amPoseEnabled. true = default.")
                .define("manedWolfPose", true);

        SEAL_POSE = BUILDER
                .comment("Sleep pose for the seal (head down on the ground, flippers tucked back). Also needs amPoseEnabled.",
                        "true = default.")
                .define("sealPose", true);

        WARPED_TOAD_POSE = BUILDER
                .comment("Sleep pose for the warped toad (squatting flat, eyes sunk). Its closed eyes are its own blink",
                        "texture, switched by closedEyes. Also needs amPoseEnabled. true = default.")
                .define("warpedToadPose", true);

        // --- wave 3a Alex's Mobs ---
        BISON_POSE = BUILDER
                .comment("Sleep pose for the bison (lying on its belly, legs folded under, head resting low). Also needs",
                        "amPoseEnabled. true = default.")
                .define("bisonPose", true);

        GAZELLE_POSE = BUILDER
                .comment("Sleep pose for the gazelle (legs folded under, neck curled back along the flank). Also needs",
                        "amPoseEnabled. true = default.")
                .define("gazellePose", true);

        TUSKLIN_POSE = BUILDER
                .comment("Sleep pose for the tusklin (lying on its belly, legs folded under, head resting low). Also needs",
                        "amPoseEnabled. true = default.")
                .define("tusklinPose", true);

        ANTEATER_POSE = BUILDER
                .comment("Sleep pose for the anteater (curled on its side, snout tucked, the big tail laid over the body).",
                        "Also needs amPoseEnabled. true = default.")
                .define("anteaterPose", true);

        GELADA_MONKEY_POSE = BUILDER
                .comment("Sleep pose for the gelada monkey (curled on its side, head down on its arms). Also needs",
                        "amPoseEnabled. true = default.")
                .define("geladaMonkeyPose", true);

        PLATYPUS_POSE = BUILDER
                .comment("Sleep pose for the platypus (flat on its belly, curled a little, bill resting on the ground). Also",
                        "needs amPoseEnabled. true = default.")
                .define("platypusPose", true);

        KOMODO_DRAGON_POSE = BUILDER
                .comment("Sleep pose for the komodo dragon (flat on its belly, legs sprawled, chin on the ground, tail curved",
                        "round). Also needs amPoseEnabled. true = default.")
                .define("komodoDragonPose", true);

        EMU_POSE = BUILDER
                .comment("Sleep pose for the emu (sitting on its folded legs, neck folded back, head resting on its back).",
                        "Also needs amPoseEnabled. true = default.")
                .define("emuPose", true);

        SHOEBILL_POSE = BUILDER
                .comment("Sleep pose for the shoebill (standing, neck pulled in, bill resting on its chest). Also needs",
                        "amPoseEnabled. true = default.")
                .define("shoebillPose", true);

        ANACONDA_POSE = BUILDER
                .comment("Sleep pose for the anaconda head (still, jaw closed on the ground; the body lies in a loose coil,",
                        "which the server arranges). Also needs amPoseEnabled. true = default.")
                .define("anacondaPose", true);

        CROCODILE_POSE = BUILDER
                .comment("Sleep pose for the crocodile (flat on its belly, legs sprawled, jaw closed on the ground, tail",
                        "curved). Also needs amPoseEnabled. true = default.")
                .define("crocodilePose", true);

        CAIMAN_POSE = BUILDER
                .comment("Sleep pose for the caiman (flat on its belly, legs sprawled, jaw closed on the ground, tail",
                        "curved). Also needs amPoseEnabled. true = default.")
                .define("caimanPose", true);

        AM_POSE_TICKS = BUILDER
                .comment("How many ticks a raccoon or tasmanian devil takes to settle into its sleep pose, and to get up again",
                        "(20 ticks = 1 second; the movement is eased at both ends). Range 1..60, default 25.")
                .defineInRange("amPoseTicks", 25, 1, 60);

        BUILDER.pop(2);
        SPEC = BUILDER.build();
    }

    public static boolean animEnabled() {
        try {
            return ANIM_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean useNativeClipsForNatSleepers() {
        try {
            return USE_NATIVE_CLIPS_FOR_NAT_SLEEPERS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean closedEyes() {
        try {
            return CLOSED_EYES.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean amPoseEnabled() {
        try {
            return AM_POSE_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean raccoonPose() {
        try {
            return RACCOON_POSE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    public static boolean tasmanianDevilPose() {
        try {
            return TASMANIAN_DEVIL_POSE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    // --- wave 2 Alex's Mobs per-mob pose toggles (true when not loaded yet) ---
    public static boolean gorillaPose() { return amW2Flag(GORILLA_POSE); }
    public static boolean capuchinMonkeyPose() { return amW2Flag(CAPUCHIN_MONKEY_POSE); }
    public static boolean kangarooPose() { return amW2Flag(KANGAROO_POSE); }
    public static boolean sugarGliderPose() { return amW2Flag(SUGAR_GLIDER_POSE); }
    public static boolean skunkPose() { return amW2Flag(SKUNK_POSE); }
    public static boolean manedWolfPose() { return amW2Flag(MANED_WOLF_POSE); }
    public static boolean sealPose() { return amW2Flag(SEAL_POSE); }
    public static boolean warpedToadPose() { return amW2Flag(WARPED_TOAD_POSE); }
    // --- wave 3a (same helper: true when not loaded yet) ---
    public static boolean bisonPose() { return amW2Flag(BISON_POSE); }
    public static boolean gazellePose() { return amW2Flag(GAZELLE_POSE); }
    public static boolean tusklinPose() { return amW2Flag(TUSKLIN_POSE); }
    public static boolean anteaterPose() { return amW2Flag(ANTEATER_POSE); }
    public static boolean geladaMonkeyPose() { return amW2Flag(GELADA_MONKEY_POSE); }
    public static boolean platypusPose() { return amW2Flag(PLATYPUS_POSE); }
    // --- wave 3b/3c (same helper: true when not loaded yet) ---
    public static boolean komodoDragonPose() { return amW2Flag(KOMODO_DRAGON_POSE); }
    public static boolean emuPose() { return amW2Flag(EMU_POSE); }
    public static boolean shoebillPose() { return amW2Flag(SHOEBILL_POSE); }
    public static boolean anacondaPose() { return amW2Flag(ANACONDA_POSE); }
    public static boolean crocodilePose() { return amW2Flag(CROCODILE_POSE); }
    public static boolean caimanPose() { return amW2Flag(CAIMAN_POSE); }

    private static boolean amW2Flag(ForgeConfigSpec.BooleanValue v) {
        try {
            return v.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Clamped 1..60, default 25. Never 0 (it is a divisor). */
    public static int amPoseTicks() {
        try {
            return Math.max(1, Math.min(60, AM_POSE_TICKS.get()));
        } catch (Throwable t) {
            return 25;
        }
    }

    /** Wave 2: BB clips on the Naturalist boar and hippo; true when not loaded yet. */
    public static boolean useBbClipsForNatSleepers() {
        try {
            return USE_BB_CLIPS_FOR_NAT_SLEEPERS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Wave 3b/3c: the alligator's BB sleep clips; true when not loaded yet. */
    public static boolean alligatorPose() {
        try {
            return ALLIGATOR_POSE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Wave 3d: the giraffe's BB sleep clips; true when not loaded yet. */
    public static boolean giraffePose() {
        try {
            return GIRAFFE_POSE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Clamped 0..40, default 10. */
    public static int lieDownTicks() {
        try {
            return Math.max(0, Math.min(40, LIE_DOWN_TICKS.get()));
        } catch (Throwable t) {
            return 10;
        }
    }
}
