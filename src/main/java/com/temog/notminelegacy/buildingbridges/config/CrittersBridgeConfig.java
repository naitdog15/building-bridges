package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Critters and Companions x Naturalist snail/dragonfly bridges.
 * Stored in {@code config/buildingbridges/critters-and-companions-&-naturalist-snails-dragonflies.toml}.
 * More options will be added later as new [sections]; every value is read at the moment it is
 * used (never at registration time), so a runtime TOML edit takes effect immediately.
 */
public final class CrittersBridgeConfig {

    private CrittersBridgeConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /** Wild CAC dragonflies flee from the entities their ecosystem spec lists as fears. */
    public static final ForgeConfigSpec.BooleanValue FLYING_FEAR_AVOID;

    /** [spawns] drop Naturalist snail spawns and map their habitat to the CAC snail. */
    public static final ForgeConfigSpec.BooleanValue SUPERSEDE_SNAIL_SPAWNS;
    /** [spawns] drop Naturalist dragonfly spawns and map their habitat to the CAC dragonfly. */
    public static final ForgeConfigSpec.BooleanValue SUPERSEDE_DRAGONFLY_SPAWNS;

    /** [migration] convert runtime-created Naturalist snails/dragonflies. */
    public static final ForgeConfigSpec.BooleanValue CONVERT_NEWLY_CREATED;
    /** [migration] convert Naturalist snails/dragonflies loaded from saved chunks. */
    public static final ForgeConfigSpec.BooleanValue CONVERT_LEGACY_FROM_DISK;
    /** [migration] conversion cap per server tick. */
    public static final ForgeConfigSpec.IntValue MAX_PER_TICK;

    /** [bucket] right-click a CAC snail with an empty bucket to get a Naturalist snail bucket. */
    public static final ForgeConfigSpec.BooleanValue BUCKET_CRITTER_SNAIL;

    /**
     * [colours] dyeing CAC snails with dyes (water bottle washes) and rendering the colour.
     * Server authoritative, clients render what they receive: this COMMON option is not synced, so
     * only server-side logic (dye/wash) reads it; clients render any colour they were sent.
     */
    public static final ForgeConfigSpec.BooleanValue SNAIL_COLOURS;

    /**
     * Runtime-safe read of {@link #SNAIL_COLOURS}: defaults to true when the config is not loaded
     * yet. Server-side use only; client rendering must not depend on it.
     */
    public static boolean snailColoursEnabled() {
        try {
            return SNAIL_COLOURS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * [colours] CAC dragonfly variants (blue/green/red), their texture and the froglass drop.
     * Server authoritative, clients render what they receive: only server-side logic (variant
     * assignment, drops) reads this unsynced COMMON option; clients render any variant they were sent.
     */
    public static final ForgeConfigSpec.BooleanValue DRAGONFLY_COLOURS;

    /** Runtime-safe read of {@link #DRAGONFLY_COLOURS}: true when the config is not loaded yet. */
    public static boolean dragonflyColoursEnabled() {
        try {
            return DRAGONFLY_COLOURS.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** [eggs] CAC snail breeding produces a pregnancy and a Naturalist snail egg block instead of a live baby. */
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAC_SNAIL_EGG_LAYING;
    /** [eggs] highest light level at which a pregnant snail will lay. */
    public static final ForgeConfigSpec.IntValue SNAIL_EGG_MAX_LIGHT;
    /** [eggs] radius (blocks) of the crowding check around the laying spot. */
    public static final ForgeConfigSpec.IntValue SNAIL_EGG_DENSITY_RADIUS;
    /** [eggs] no laying while CAC snails plus snail-egg blocks within the radius reach this count. */
    public static final ForgeConfigSpec.IntValue SNAIL_EGG_DENSITY_CAP;

    /** [audio] master switch of the client-side Naturalist sound bridges. CLIENT preference, not synced. */
    public static final ForgeConfigSpec.BooleanValue CRITTER_AUDIO_BRIDGE;
    /** [audio] play Naturalist's forward/back crawl sounds for CAC snails. CLIENT preference, not synced. */
    public static final ForgeConfigSpec.BooleanValue SNAIL_CRAWL_SOUNDS;
    /** [audio] max number of nearby snails given crawl sounds. CLIENT preference, not synced. */
    public static final ForgeConfigSpec.IntValue SNAIL_CRAWL_MAX_TRACKED;
    /** [audio] what to do with Naturalist's dragonfly loop: REPLACE CAC's hum, LAYER under it, or OFF. */
    public static final ForgeConfigSpec.EnumValue<DragonflyHumMode> DRAGONFLY_HUM_MODE;
    /** [audio] max dragonflies whose CAC hum is replaced in REPLACE mode (the rest keep CAC's hum). */
    public static final ForgeConfigSpec.IntValue DRAGONFLY_REPLACE_MAX_INSTANCES;
    /** [audio] volume of the Naturalist dragonfly loop layer (CAC's own loop plays at 0.8). CLIENT preference, not synced. */
    public static final ForgeConfigSpec.DoubleValue DRAGONFLY_LOOP_VOLUME;
    /** [audio] max concurrent Naturalist dragonfly loop instances. CLIENT preference, not synced. */
    public static final ForgeConfigSpec.IntValue DRAGONFLY_LOOP_MAX_INSTANCES;

    static {
        BUILDER.comment("Dragonfly behaviour added by Building Bridges.").push("dragonfly");

        FLYING_FEAR_AVOID = BUILDER
                .comment("Wild Critters and Companions dragonflies flee (in 3D, through the air) from the",
                        "entities listed as fears in their ecosystem data. Tamed dragonflies never run this.",
                        "true = default.")
                .define("flyingFearAvoid", true);

        BUILDER.pop();

        BUILDER.comment("Natural spawn mapping (read when the world loads; restart the world after changing).",
                "Only active when both mods are loaded.").push("spawns");

        SUPERSEDE_SNAIL_SPAWNS = BUILDER
                .comment("Remove Naturalist snails from biome spawn lists and add Critters and Companions",
                        "snails in the Naturalist habitat that CAC does not already cover. true = default.")
                .define("supersedeSnailSpawns", true);

        SUPERSEDE_DRAGONFLY_SPAWNS = BUILDER
                .comment("Remove Naturalist dragonflies from biome spawn lists and add Critters and Companions",
                        "dragonflies in the Naturalist habitat that CAC does not already cover. true = default.")
                .define("supersedeDragonflySpawns", true);

        BUILDER.pop();

        BUILDER.comment("Conversion of Naturalist snails/dragonflies into Critters and Companions ones.",
                "WARNING: conversion is IRREVERSIBLE. If Critters and Companions is later removed from the",
                "world, every converted mob is deleted by the game. Only active when both mods are loaded.")
                .push("migration");

        CONVERT_NEWLY_CREATED = BUILDER
                .comment("Convert Naturalist snails/dragonflies that are newly created at runtime (egg hatching,",
                        "spawn eggs, dispensers, breeding, bucket release, /summon) into the Critters and",
                        "Companions equivalent. Irreversible. true = default.")
                .define("convertNewlyCreated", true);

        CONVERT_LEGACY_FROM_DISK = BUILDER
                .comment("Also convert Naturalist snails/dragonflies already saved in the world when their chunk",
                        "loads. true = default. Takes effect ONLY while BOTH Naturalist and Critters and",
                        "Companions are loaded; with either one missing nothing is converted.",
                        "WARNING: irreversible once Critters and Companions is removed from the world. While",
                        "both mods are still loaded, '/buildingbridges convert_legacy reverse' converts the",
                        "mobs back (the undo path). Try this on a COPY of your world first.",
                        "(The /buildingbridges convert_legacy command works regardless of this switch.)")
                .define("convertLegacyFromDisk", true);

        MAX_PER_TICK = BUILDER
                .comment("Maximum conversions performed per server tick (the rest wait for the next tick).")
                .defineInRange("maxPerTick", 16, 1, 256);

        BUILDER.pop();

        BUILDER.comment("Bucketing a Critters and Companions snail into a Naturalist snail bucket (releasing",
                "the bucket gives a Critters and Companions snail again via the migration). Only active when",
                "both mods are loaded.").push("bucket");

        BUCKET_CRITTER_SNAIL = BUILDER
                .comment("Right-clicking a wild, adult, untamed Critters and Companions snail with an empty",
                        "bucket turns it into a Naturalist snail bucket. true = default.")
                .define("bucketCritterSnail", true);

        BUILDER.pop();

        BUILDER.comment("Naturalist-style snail dyeing for Critters and Companions snails. Only active when",
                "both mods are loaded. Colours are stored per snail and synced to clients; the client",
                "texture is generated at runtime from the two mods' own textures (nothing is shipped).")
                .push("colours");

        SNAIL_COLOURS = BUILDER
                .comment("Right-click a Critters and Companions snail with a dye to colour it (a water bottle",
                        "washes it back to normal) and render the colour. When this is off on the SERVER, new",
                        "dyeing/washing stops. Colours already stored on snails are kept and are still synced to",
                        "and rendered by clients (clients render whatever the server sends; this option is not",
                        "synced). true = default.")
                .define("snailColours", true);

        DRAGONFLY_COLOURS = BUILDER
                .comment("Critters and Companions dragonflies get a permanent blue, green or red variant",
                        "(assigned once, saved and synced), rendered with a runtime-generated texture, and a",
                        "dragonfly eaten by a frog drops the matching Naturalist froglass. When this is off on",
                        "the SERVER, new variant assignment and froglass drops stop. Variants already stored are",
                        "kept and are still synced to and rendered by clients (clients render whatever the",
                        "server sends; this option is not synced). true = default.")
                .define("dragonflyColours", true);

        BUILDER.pop();

        BUILDER.comment("Egg laying for Critters and Companions snails (Naturalist-style). Only active when both",
                "mods are loaded and Naturalist's snail egg block exists. All values are read at the moment",
                "of use, so edits take effect without a restart.").push("eggs");

        ENABLE_CAC_SNAIL_EGG_LAYING = BUILDER
                .comment("Breeding two Critters and Companions snails no longer spawns a live baby. One parent",
                        "becomes pregnant (saved with the snail), walks to a suitable moist spot and lays a",
                        "Naturalist snail egg block, which hatches into baby snails (converted to Critters and",
                        "Companions babies; needs [migration] convertNewlyCreated). Hatchlings are always wild.",
                        "Snails that were already born are unaffected. false = ordinary live babies. true = default.")
                .define("enableCacSnailEggLaying", true);

        SNAIL_EGG_MAX_LIGHT = BUILDER
                .comment("Highest light level at the laying spot (snails prefer shade).")
                .defineInRange("snailEggMaxLight", 12, 0, 15);

        SNAIL_EGG_DENSITY_RADIUS = BUILDER
                .comment("Radius in blocks of the crowding check (snails plus snail eggs) around the laying spot.")
                .defineInRange("snailEggDensityRadius", 16, 1, 32);

        SNAIL_EGG_DENSITY_CAP = BUILDER
                .comment("A snail will not lay while this many snails plus snail egg blocks are already within",
                        "the density radius (the pregnancy is kept and retried later).")
                .defineInRange("snailEggDensityCap", 8, 1, 64);

        BUILDER.pop();

        BUILDER.comment("Client-side Naturalist sounds for Critters and Companions snails/dragonflies. Only active",
                "when both mods are loaded, and only ever read on the CLIENT at the moment of use. These are",
                "per-player CLIENT preferences: they are NOT synced and the server ignores them, which is",
                "intentional because audio is purely client-local (a dedicated server is unaffected).")
                .push("audio");

        CRITTER_AUDIO_BRIDGE = BUILDER
                .comment("Master switch for the audio bridge (snail crawl sounds and the Naturalist dragonfly loop).",
                        "true = default.")
                .define("critterAudioBridge", true);

        SNAIL_CRAWL_SOUNDS = BUILDER
                .comment("Play Naturalist's snail 'forward'/'back' crawl sounds alternately while a Critters and",
                        "Companions snail crawls or climbs (layered on top of CAC's own walk loop).",
                        "Requires critterAudioBridge. true = default.")
                .define("snailCrawlSounds", true);

        SNAIL_CRAWL_MAX_TRACKED = BUILDER
                .comment("At most this many of the nearest snails (within 16 blocks) get crawl sounds. 0 = none.")
                .defineInRange("snailCrawlMaxTracked", 8, 0, 32);

        DRAGONFLY_HUM_MODE = BUILDER
                .comment("What to do with Naturalist's dragonfly wing loop for Critters and Companions dragonflies.",
                        "REPLACE (default) = silence CAC's own dragonfly hum and play Naturalist's loop instead, at",
                        "CAC's original volume (0.8; silent while the dragonfly sits). Dragonflies beyond",
                        "dragonflyReplaceMaxInstances keep CAC's hum. If the Naturalist loop cannot run (sound",
                        "missing, audio bridge off, repeated errors) CAC's hum is restored.",
                        "LAYER = keep CAC's hum and add Naturalist's loop very softly, pitch-matched (see",
                        "dragonflyLoopVolume / dragonflyLoopMaxInstances).",
                        "OFF = no Naturalist hum, CAC untouched.",
                        "Supersedes the old boolean 'dragonflyLoopLayer' (an old key left in the file is ignored).",
                        "Requires critterAudioBridge for REPLACE and LAYER. Client preference, not synced.")
                .defineEnum("dragonflyHumMode", DragonflyHumMode.REPLACE);

        DRAGONFLY_REPLACE_MAX_INSTANCES = BUILDER
                .comment("REPLACE mode: at most this many dragonflies get Naturalist's loop in place of CAC's hum",
                        "(first come, first served; a dragonfly beyond the cap keeps CAC's own hum, so none go silent).",
                        "0 = nothing is replaced. Default 8.")
                .defineInRange("dragonflyReplaceMaxInstances", 8, 0, 32);

        DRAGONFLY_LOOP_VOLUME = BUILDER
                .comment("LAYER mode only: volume of the Naturalist dragonfly loop layer (CAC's own loop plays at 0.8, so 0.15 is",
                        "a faint shimmer under it). 0.0 = silent, 1.0 = louder than CAC's. Default 0.15.")
                .defineInRange("dragonflyLoopVolume", 0.15D, 0.0D, 1.0D);

        DRAGONFLY_LOOP_MAX_INSTANCES = BUILDER
                .comment("LAYER mode only: at most this many of the nearest dragonflies get the Naturalist loop. 0 = none.")
                .defineInRange("dragonflyLoopMaxInstances", 3, 0, 16);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    /** [audio] dragonflyHumMode values. */
    public enum DragonflyHumMode { REPLACE, LAYER, OFF }
}
