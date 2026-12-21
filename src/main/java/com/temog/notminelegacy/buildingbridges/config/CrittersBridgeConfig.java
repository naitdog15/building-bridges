package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Forge COMMON config for the Critters and Companions x Naturalist snail/dragonfly bridges.
 * Stored in {@code config/buildingbridges/critters-and-companions-&-naturalist-snails-dragonflies.toml}.
 * More options will be added later as new [sections]; every value is read at the moment it is
 * used (never at registration time), so a runtime TOML edit takes effect immediately.
 */
public final class CrittersBridgeConfig {

    private CrittersBridgeConfig() {}

    /** The file this spec is registered under (BuildingBridges registerConfig, CatalogPart23, the client value mirror). */
    public static final String FILE = "buildingbridges/critters-and-companions-&-naturalist-snails-dragonflies.toml";

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /**
     * Whole-bridge master switch (config UI). When false the bridge does nothing: no spawn supersession (applied at the next
     * world load), no conversion of Naturalist snails/dragonflies, no snail bucket, colours, egg laying, dragonfly fear
     * avoidance, Critters and Companions sleep cycles or sounds, no Naturalist-style audio, no Gary name rule, and the
     * Naturalist spawn eggs show again. Read at use time through {@link #bridgeEnabled()} (never at construction).
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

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

    /** True unless the whole-bridge master switch is off. Fail-open until the config has loaded. Server and common code. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }

    /** Client-physical form of {@link #bridgeEnabled()}: resolves through the server value mirror (spawn eggs, audio, Gary rule). */
    public static boolean bridgeEnabledMirrored() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, MASTER_ENABLED);
    }

    /**
     * Runtime-safe read of {@link #SNAIL_COLOURS}: defaults to true when the config is not loaded
     * yet. Server-side use only; client rendering must not depend on it. False while the master is off.
     */
    public static boolean snailColoursEnabled() {
        try {
            return bridgeEnabled() && SNAIL_COLOURS.get();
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

    /** Runtime-safe read of {@link #DRAGONFLY_COLOURS}: true when the config is not loaded yet. False while the master is off. */
    public static boolean dragonflyColoursEnabled() {
        try {
            return bridgeEnabled() && DRAGONFLY_COLOURS.get();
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

    // ------------------------------------------------------------------------------------------
    // [sleep] and [sleep.sound]: CAC sleep cycles + their sounds. SERVER-side values (the sleep
    // goal and the sound player run on the server). Every accessor below is runtime-safe: reading
    // before the config has loaded returns the default and never throws.
    // ------------------------------------------------------------------------------------------

    /** [sleep] master switch of the CAC sleep cycles. */
    public static final ForgeConfigSpec.BooleanValue SLEEP_ENABLED;
    /** [sleep] shelter searches allowed per level per game tick. */
    public static final ForgeConfigSpec.IntValue SLEEP_MAX_SHELTER_SEARCHES_PER_TICK;
    /** [sleep] entity ids that never sleep. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SLEEP_DISABLED_MOBS;

    /** [sleep.sound] master switch of the sleep sounds. */
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_MASTER_VOLUME;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_PITCH_JITTER;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_BREATH_INTERVAL_SCALE;
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_RARE_CHANCE_SCALE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_PLAY_SETTLE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_PLAY_WAKE;
    public static final ForgeConfigSpec.BooleanValue SLEEP_SOUND_MUTE_NATIVE_AMBIENT;
    /** [sleep.sound] pitch multiplier applied to every sleep sound of a BABY mob. */
    public static final ForgeConfigSpec.DoubleValue SLEEP_SOUND_BABY_PITCH_MULTIPLIER;

    /**
     * Volume multiplier applied to every sleep sound of a BABY mob (constant, not configurable: a baby is a
     * little quieter than an adult; the final volume still obeys the master and per-mob volume).
     */
    public static final float SLEEP_SOUND_BABY_VOLUME_MULTIPLIER = 0.85F;

    /** Default of {@link #SLEEP_DISABLED_MOBS}: the 11 mobs the user answered NO for (data profiles ship, behaviour is off). */
    private static final List<String> SLEEP_DISABLED_MOBS_DEFAULT = List.of(
            "crittersandcompanions:dragonfly",
            "crittersandcompanions:ladybug",
            "crittersandcompanions:stag_beetle",
            "crittersandcompanions:weevil",
            "crittersandcompanions:jumping_spider",
            "crittersandcompanions:leaf_insect",
            "crittersandcompanions:roly_poly",
            "crittersandcompanions:stick_bug",
            "crittersandcompanions:koi_fish",
            "crittersandcompanions:sea_bunny",
            "crittersandcompanions:dumbo_octopus");

    /** Mobs with a per-mob [sleep.sound.&lt;mob&gt;] table (the five full-treatment mobs). */
    private static final List<String> SLEEP_SOUND_MOB_KEYS =
            List.of("ferret", "red_panda", "otter", "shima_enaga", "snail");

    /** Backing values of one [sleep.sound.&lt;mob&gt;] table. */
    private record MobSoundValues(
            ForgeConfigSpec.BooleanValue enabled,
            ForgeConfigSpec.DoubleValue volume,
            ForgeConfigSpec.DoubleValue pitch,
            ForgeConfigSpec.IntValue breathMinTicks,
            ForgeConfigSpec.IntValue breathMaxTicks,
            ForgeConfigSpec.DoubleValue rareChance) {}

    private static final Map<String, MobSoundValues> SLEEP_SOUND_MOBS;

    /**
     * Immutable per-mob sleep-sound settings with the contract's sentinels: {@code breathMinTicks}
     * / {@code breathMaxTicks} 0 = use the data interval; {@code rareChance} -1 = use the data chance.
     */
    public record MobSoundCfg(boolean enabled, float volume, float pitch,
                              int breathMinTicks, int breathMaxTicks, float rareChance) {
        /** Values used for an unknown mob key or before the config is loaded. */
        public static final MobSoundCfg DEFAULTS = new MobSoundCfg(true, 1.0F, 1.0F, 0, 0, -1.0F);
    }

    /** Cache for {@link #sleepDisabledMobs()}: rebuilt only when Forge hands out a different list instance. */
    private static volatile DisabledCache disabledCache = new DisabledCache(null, Set.of());

    private record DisabledCache(List<?> source, Set<String> ids) {}

    /** Runtime-safe read of {@link #SLEEP_ENABLED}: true when the config is not loaded yet. False while the master is off. */
    public static boolean sleepEnabled() {
        try {
            return bridgeEnabled() && SLEEP_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Shelter searches per level per tick, clamped 1..16, default 4. */
    public static int sleepMaxShelterSearchesPerTick() {
        try {
            return Math.max(1, Math.min(16, SLEEP_MAX_SHELTER_SEARCHES_PER_TICK.get()));
        } catch (Throwable t) {
            return 4;
        }
    }

    /**
     * Entity ids (normalised {@code namespace:path}) that never sleep. Entries that are not valid
     * resource locations are skipped. Never null, never throws, immutable. Before the config is
     * loaded the 11 default NO-mob ids are returned.
     */
    public static Set<String> sleepDisabledMobs() {
        List<? extends String> raw;
        try {
            raw = SLEEP_DISABLED_MOBS.get();
        } catch (Throwable t) {
            raw = SLEEP_DISABLED_MOBS_DEFAULT;
        }
        DisabledCache cache = disabledCache;
        if (cache.source() == raw) {
            return cache.ids();
        }
        Set<String> out = new LinkedHashSet<>();
        if (raw != null) {
            for (Object o : raw) {
                if (!(o instanceof String s)) {
                    continue;
                }
                ResourceLocation id = ResourceLocation.tryParse(s.trim());
                if (id != null) {
                    out.add(id.toString());
                }
            }
        }
        Set<String> ids = Collections.unmodifiableSet(out);
        disabledCache = new DisabledCache(raw, ids);
        return ids;
    }

    /** [sleep.sound] enabled: true when not loaded yet. False while the master is off. */
    public static boolean soundEnabled() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Master volume multiplier, clamped 0..2, default 1.0. */
    public static float soundMasterVolume() {
        try {
            return clampF(SLEEP_SOUND_MASTER_VOLUME.get(), 0.0F, 2.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    /** Random pitch jitter amplitude (+/-), clamped 0..0.5, default 0.08. */
    public static float soundPitchJitter() {
        try {
            return clampF(SLEEP_SOUND_PITCH_JITTER.get(), 0.0F, 0.5F);
        } catch (Throwable t) {
            return 0.08F;
        }
    }

    /** Multiplier on the data breath interval, clamped 0.25..4, default 1.0. */
    public static float soundBreathIntervalScale() {
        try {
            return clampF(SLEEP_SOUND_BREATH_INTERVAL_SCALE.get(), 0.25F, 4.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    /** Multiplier on the rare-sound chance, clamped 0..3, default 1.0. */
    public static float soundRareChanceScale() {
        try {
            return clampF(SLEEP_SOUND_RARE_CHANCE_SCALE.get(), 0.0F, 3.0F);
        } catch (Throwable t) {
            return 1.0F;
        }
    }

    /** Pitch multiplier for the sleep sounds of baby mobs, clamped 0.5..2, default 1.3. */
    public static float soundBabyPitchMultiplier() {
        try {
            return clampF(SLEEP_SOUND_BABY_PITCH_MULTIPLIER.get(), 0.5F, 2.0F);
        } catch (Throwable t) {
            return 1.3F;
        }
    }

    /** Volume multiplier for the sleep sounds of baby mobs: the constant {@link #SLEEP_SOUND_BABY_VOLUME_MULTIPLIER} (0.85). */
    public static float soundBabyVolumeMultiplier() {
        return SLEEP_SOUND_BABY_VOLUME_MULTIPLIER;
    }

    /** Play the settle sound when a mob goes to sleep. Default true. */
    public static boolean soundPlaySettle() {
        try {
            return SLEEP_SOUND_PLAY_SETTLE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Play the wake sound when a mob wakes up. Default true. */
    public static boolean soundPlayWake() {
        try {
            return SLEEP_SOUND_PLAY_WAKE.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Silence the mob's own ambient sound while it sleeps. Default true. False while the master is off (native ambient stays). */
    public static boolean soundMuteNativeAmbient() {
        try {
            return bridgeEnabled() && SLEEP_SOUND_MUTE_NATIVE_AMBIENT.get();
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * Per-mob sleep-sound settings for {@code ferret, red_panda, otter, shima_enaga, snail}. An
     * unknown key (or a read before the config is loaded) returns {@link MobSoundCfg#DEFAULTS}.
     * Clamped: volume 0..2, pitch 0.5..1.5, breath ticks 0..24000 (max raised to min when both are
     * set and max &lt; min), rareChance -1 (sentinel) or 0..1.
     */
    public static MobSoundCfg soundMob(String mob) {
        MobSoundValues v = mob == null ? null : SLEEP_SOUND_MOBS.get(mob);
        if (v == null) {
            return MobSoundCfg.DEFAULTS;
        }
        try {
            int min = Math.max(0, Math.min(24000, v.breathMinTicks().get()));
            int max = Math.max(0, Math.min(24000, v.breathMaxTicks().get()));
            if (min > 0 && max > 0 && max < min) {
                max = min;
            }
            float rare = (float) v.rareChance().get().doubleValue();
            rare = rare < 0.0F ? -1.0F : Math.min(1.0F, rare);
            return new MobSoundCfg(
                    v.enabled().get(),
                    clampF(v.volume().get(), 0.0F, 2.0F),
                    clampF(v.pitch().get(), 0.5F, 1.5F),
                    min, max, rare);
        } catch (Throwable t) {
            return MobSoundCfg.DEFAULTS;
        }
    }

    private static float clampF(Double value, float lo, float hi) {
        if (value == null || value.isNaN()) {
            return lo;
        }
        return (float) Math.max(lo, Math.min(hi, value));
    }

    static {
        BUILDER.comment("Master switch for the Critters and Companions x Naturalist bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, nothing of this bridge acts: Naturalist snails and",
                        "dragonflies are no longer converted or superseded in spawns, and the snail bucket, colours, egg",
                        "laying, dragonfly fear avoidance, Critters and Companions sleep cycles and sounds, the Naturalist",
                        "audio and the Gary name rule stop. Everything except the natural spawn lists takes effect live;",
                        "spawn lists are read when the world loads. Your other settings are kept. true = default.")
                .define("enabled", true);
        BUILDER.pop();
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

        BUILDER.comment("Sleep cycles of wild Critters and Companions mobs (SERVER setting). Wild mobs wind down",
                "in their rest window, go to shelter or sleep in place, and wake on danger. All values are read",
                "at the moment of use, so edits take effect without a restart.").push("sleep");

        SLEEP_ENABLED = BUILDER
                .comment("Master switch for the Critters and Companions sleep cycles. false = no mob sleeps",
                        "(sleeping mobs wake up). true = default.")
                .define("enableCacSleepCycles", true);

        SLEEP_MAX_SHELTER_SEARCHES_PER_TICK = BUILDER
                .comment("Shelter searches allowed per level per game tick (a performance budget; the rest wait",
                        "for the next tick). Range 1..16, default 4.")
                .defineInRange("maxShelterSearchesPerTick", 4, 1, 16);

        SLEEP_DISABLED_MOBS = BUILDER
                .comment("Entity ids that never sleep, written as 'namespace:path' strings. The data profiles for",
                        "these mobs still ship; delete an entry to switch that mob's sleep cycle on.",
                        "Entries that are not valid resource locations are skipped.",
                        "Default: the 11 mobs that are off for now (dragonfly, ladybug, stag_beetle, weevil,",
                        "jumping_spider, leaf_insect, roly_poly, stick_bug, koi_fish, sea_bunny, dumbo_octopus).")
                .defineList("disabledMobs", SLEEP_DISABLED_MOBS_DEFAULT, o -> o instanceof String);

        BUILDER.comment("Sounds of sleeping mobs (SERVER setting; the server plays them to nearby players).",
                "Only the five full-treatment mobs make sleep sounds: ferret, red_panda, otter, shima_enaga, snail.",
                "FINAL VALUE RULE (data = the numbers in the mob's sleep_cycle 'sounds' data block):",
                "  volume   = data.volume * masterVolume * <mob>.volume",
                "  pitch    = data.pitch * <mob>.pitch * (1 + random(-pitchJitter, +pitchJitter))",
                "  interval = (<mob>.breathMinTicks/breathMaxTicks if > 0, else the data interval * breathIntervalScale)",
                "  rare chance = (<mob>.rareChance if >= 0, else data.chance) * rareChanceScale, clamped 0..1.",
                "  BABIES (mob.isBaby()): pitch is also multiplied by babyPitchMultiplier and volume by a fixed 0.85;",
                "  the pitch is clamped to 0.5..2.0 after every multiplier.",
                "These sounds are placeholders and may be replaced later.").push("sound");

        SLEEP_SOUND_ENABLED = BUILDER
                .comment("Master switch for all sleep sounds (settle, breath, rare, wake, water lap). true = default.")
                .define("enabled", true);

        SLEEP_SOUND_MASTER_VOLUME = BUILDER
                .comment("Master volume multiplier applied to every sleep sound. Range 0..2, default 1.0.",
                        "NOTE: in Minecraft a volume above 1.0 does NOT make a sound louder; it only extends how far",
                        "away it can be heard (about 16 blocks at volume 1.0 or less, further above that). There is no",
                        "separate range setting. Use values below 1.0 to make sleep sounds quieter.")
                .defineInRange("masterVolume", 1.0D, 0.0D, 2.0D);

        SLEEP_SOUND_PITCH_JITTER = BUILDER
                .comment("Random pitch variation (plus or minus this fraction) applied to every sleep sound so",
                        "repeats do not sound identical. Range 0..0.5, default 0.08.")
                .defineInRange("pitchJitter", 0.08D, 0.0D, 0.5D);

        SLEEP_SOUND_BREATH_INTERVAL_SCALE = BUILDER
                .comment("Multiplier on the data breath interval (2.0 = breaths twice as far apart, 0.5 = twice as",
                        "often). Ignored for a mob whose breathMinTicks/breathMaxTicks override is set.",
                        "Range 0.25..4, default 1.0.")
                .defineInRange("breathIntervalScale", 1.0D, 0.25D, 4.0D);

        SLEEP_SOUND_RARE_CHANCE_SCALE = BUILDER
                .comment("Multiplier on the chance of the rare sleep sound (snore, mumble, ...). 0 = never.",
                        "The final chance is clamped to 0..1. Range 0..3, default 1.0.")
                .defineInRange("rareChanceScale", 1.0D, 0.0D, 3.0D);

        SLEEP_SOUND_PLAY_SETTLE = BUILDER
                .comment("Play the settle sound when a mob lies down to sleep. true = default.")
                .define("playSettle", true);

        SLEEP_SOUND_PLAY_WAKE = BUILDER
                .comment("Play the wake sound when a sleeping mob is woken. true = default.")
                .define("playWake", true);

        SLEEP_SOUND_MUTE_NATIVE_AMBIENT = BUILDER
                .comment("Silence the mob's own ambient sound while it sleeps, so it does not chirp or growl in",
                        "its sleep. true = default.")
                .define("muteNativeAmbient", true);

        SLEEP_SOUND_BABY_PITCH_MULTIPLIER = BUILDER
                .comment("Pitch multiplier applied to every sleep sound of a BABY mob (settle, breath, rare, wake, water",
                        "lap), on top of the other multipliers; babies are also 15 percent quieter (fixed 0.85 volume).",
                        "1.0 = same pitch as adults. Range 0.5..2.0, default 1.3.")
                .defineInRange("babyPitchMultiplier", 1.3D, 0.5D, 2.0D);

        Map<String, MobSoundValues> mobs = new LinkedHashMap<>();
        for (String mob : SLEEP_SOUND_MOB_KEYS) {
            BUILDER.comment("Per-mob sleep-sound overrides for " + mob + ". volume and pitch multiply with the data and",
                    "master values (see the final value rule above).").push(mob);
            ForgeConfigSpec.BooleanValue enabled = BUILDER
                    .comment("Play sleep sounds for this mob. true = default.")
                    .define("enabled", true);
            ForgeConfigSpec.DoubleValue volume = BUILDER
                    .comment("Volume multiplier for this mob. Range 0..2, default 1.0 (above 1.0 only extends range).")
                    .defineInRange("volume", 1.0D, 0.0D, 2.0D);
            ForgeConfigSpec.DoubleValue pitch = BUILDER
                    .comment("Pitch multiplier for this mob. Range 0.5..1.5, default 1.0.")
                    .defineInRange("pitch", 1.0D, 0.5D, 1.5D);
            ForgeConfigSpec.IntValue breathMin = BUILDER
                    .comment("Shortest ticks between breaths. 0 = use the data interval (scaled by breathIntervalScale).",
                            "Overrides the data interval only when this is above 0. Range 0..24000, default 0.")
                    .defineInRange("breathMinTicks", 0, 0, 24000);
            ForgeConfigSpec.IntValue breathMax = BUILDER
                    .comment("Longest ticks between breaths. 0 = use the data interval (scaled by breathIntervalScale).",
                            "Raised to breathMinTicks if set lower. Range 0..24000, default 0.")
                    .defineInRange("breathMaxTicks", 0, 0, 24000);
            ForgeConfigSpec.DoubleValue rare = BUILDER
                    .comment("Chance of the rare sleep sound per roll. -1 = use the data chance (default).",
                            "Otherwise 0..1, then multiplied by rareChanceScale.")
                    .defineInRange("rareChance", -1.0D, -1.0D, 1.0D);
            BUILDER.pop();
            mobs.put(mob, new MobSoundValues(enabled, volume, pitch, breathMin, breathMax, rare));
        }
        SLEEP_SOUND_MOBS = Collections.unmodifiableMap(mobs);

        BUILDER.pop(); // sound
        BUILDER.pop(); // sleep

        SPEC = BUILDER.build();
    }

    /** [audio] dragonflyHumMode values. */
    public enum DragonflyHumMode { REPLACE, LAYER, OFF }
}
