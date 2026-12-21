package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/**
 * Config for all Naturalist Bear behaviour added or modified by BuildingBridges.
 * Stored in {@code config/buildingbridges/alex-mobs-&-naturalist-bears.toml}.
 *
 * <p>Values prefixed with a percent comment are stored as integers 0–100
 * and divided by 100 when used as a float probability (user-friendlier in TOML).
 */
public final class BearConfig {

    private BearConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    // ── Master switch ─────────────────────────────────────────────────────────

    /**
     * Master switch for the whole bear bridge. Read per entity at bear construction (see
     * {@link #bridgeEnabled()}) and at den generation time, never at mod construction.
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    // ── Top-level ─────────────────────────────────────────────────────────────

    /** Whether adult bears can be tamed by throwing honey. */
    public static final ForgeConfigSpec.BooleanValue ALLOW_ADULT_TAMING;

    /**
     * Probability (0.0–1.0) that an eligible biome chunk attempts to place a bear den.
     * 0.25 = 1-in-4 forest/taiga chunks gets one attempt. 0.0 = no worldgen dens.
     * Each eligible chunk still produces at most one den regardless of this value.
     * Requires new/ungenerated chunks to take effect.
     */
    public static final ForgeConfigSpec.DoubleValue DEN_RARITY;

    // ── Den placement & spawn hierarchy ───────────────────────────────────────

    /**
     * Chunk radius to search for a suitable cave when a bear spawns.
     * The search tries 32 random surface positions within this radius.
     */
    public static final ForgeConfigSpec.IntValue DEN_SEARCH_CHUNKS;

    /**
     * Percent chance (0–100) a bear is kept as a denless roamer when no suitable cave is
     * found within the search radius. The remaining (100 − N)% are discarded so bears
     * cluster near caves rather than filling every biome uniformly. Default 25.
     */
    public static final ForgeConfigSpec.IntValue DEN_NO_CAVE_SPAWN_PERCENT;

    /**
     * Biomes in which bears will try to find or create dens. Bears in biomes not on this
     * list anchor their home to their spawn position (denless roamers). Accepts biome IDs
     * ({@code namespace:path}) and biome tags ({@code #namespace:tag}).
     */
    @SuppressWarnings("unchecked")
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DEN_SPAWN_BIOMES;

    // ── Den cave detection & decoration ───────────────────────────────────────
    // The feature finds a near-surface cave, carves its entrance to the minimum size
    // (4 wide × 5 tall), then decorates the interior. No suitable cave = no den placed.

    /** Reject caves whose horizontal (X or Z) span exceeds this — keeps out big cave systems. */
    public static final ForgeConfigSpec.IntValue DEN_MAX_HSPAN;

    /** Reject caves whose vertical (Y) span exceeds this — keeps dens shallow, not deep shafts. */
    public static final ForgeConfigSpec.IntValue DEN_MAX_VSPAN;

    /** Reject caves with fewer than this many air blocks — too small to be a den. */
    public static final ForgeConfigSpec.IntValue DEN_MIN_VOLUME;

    /** Percent chance (0–100) per eligible stone wall block to be replaced with mossy stone. */
    public static final ForgeConfigSpec.IntValue DEN_MOSS_PERCENT;

    /** Percent chance (0–100) per eligible ceiling air block to grow a cobweb. */
    public static final ForgeConfigSpec.IntValue DEN_COBWEB_PERCENT;

    /** Percent chance (0–100) that a den gets a fallen hollow log at its mouth. */
    public static final ForgeConfigSpec.IntValue DEN_HOLLOW_LOG_PERCENT;

    // ── Den resident spawning ───────────────────────────────────────────────────
    // When the den feature decorates a cave it spawns the resident bear(s) on the spot, so
    // every den has its bear (the feature is the only reliable way to co-locate them).

    /** Master toggle — if false, dens generate empty (bears must find them on their own). */
    public static final ForgeConfigSpec.BooleanValue DEN_SPAWN_RESIDENTS;

    /** Maximum adult bears spawned at a den (the cluster cap, excluding cubs). */
    public static final ForgeConfigSpec.IntValue DEN_MAX_ADULTS;

    /** 1-in-N chance to add each adult beyond the first (stops at the first failed roll). */
    public static final ForgeConfigSpec.IntValue DEN_SECOND_ADULT_CHANCE;

    /** Maximum cubs spawned at a den. */
    public static final ForgeConfigSpec.IntValue DEN_MAX_CUBS;

    /** Percent chance (0–100) per cub slot that a cub is added. */
    public static final ForgeConfigSpec.IntValue DEN_CUB_CHANCE;

    // ── Cobweb interaction ──────────────────────────────────────────────────────

    /** Percent of normal movement speed a bear keeps in a cobweb (vanilla mobs = 25). */
    public static final ForgeConfigSpec.IntValue BEAR_COBWEB_SPEED_PERCENT;

    /** Ticks a bear must be stuck in a cobweb before it can begin breaking it. */
    public static final ForgeConfigSpec.IntValue BEAR_COBWEB_BREAK_TICKS;

    /** Percent chance (0–100) per tick, past the threshold, that a bear breaks the cobweb. */
    public static final ForgeConfigSpec.IntValue BEAR_COBWEB_BREAK_CHANCE;

    // ── Taming ────────────────────────────────────────────────────────────────

    /** 1-in-N roll per honey item eaten. Lower = easier taming. */
    public static final ForgeConfigSpec.IntValue TAMING_CHANCE;

    // ── Shearing ──────────────────────────────────────────────────────────────

    /**
     * Percent chance (0–100) that a wild bear turns and attacks the player who sheared it,
     * once shearing has been refused (Neutral/temper 3+). Tamed bears never do this.
     */
    public static final ForgeConfigSpec.IntValue SHEAR_ATTACK_PERCENT;

    // ── Temper ────────────────────────────────────────────────────────────────

    /**
     * Ticks IS_HONEYED companion window lasts after eating honey (~90 s at 20 tps = 1800).
     * During this window temper-1 bears follow owner and temper-2 bears stay tethered.
     */
    public static final ForgeConfigSpec.IntValue HONEYED_DURATION_TICKS;

    /**
     * Ticks IS_BERRIED window lasts for adult bears after eating berries (~100 s = 2000 ticks).
     * Cubs use a fixed short duration regardless of this setting.
     */
    public static final ForgeConfigSpec.IntValue BERRIED_DURATION_TICKS;

    /** Percent chance (0–100) per honey item eaten to lower temper by 1. */
    public static final ForgeConfigSpec.IntValue HONEY_SOFTEN_PERCENT;

    /** Percent chance (0–100) per berry item eaten to lower temper by 1. */
    public static final ForgeConfigSpec.IntValue BERRY_SOFTEN_PERCENT;

    /** Minimum honey/berry tribute count before a temper-4 bear softens to 3. */
    public static final ForgeConfigSpec.IntValue TRIBUTE_MIN;

    /** Maximum honey/berry tribute count before a temper-4 bear softens to 3. */
    public static final ForgeConfigSpec.IntValue TRIBUTE_MAX;

    /**
     * Ticks before an Enraged (temper-5 locked) bear auto-unlocks.
     * 72000 = 3 in-game days. Set 0 to disable auto-unlock.
     */
    public static final ForgeConfigSpec.IntValue ENRAGED_DURATION_TICKS;

    /** Blocks radius within which an armed player (sword/axe/shears) raises bear temper every 60 ticks. */
    public static final ForgeConfigSpec.IntValue WEAPON_RAISE_RANGE;

    // ── Combat ────────────────────────────────────────────────────────────────

    /** Ticks after killing prey before bear hunts again (~5 min = 6000 ticks). */
    public static final ForgeConfigSpec.IntValue HUNT_COOLDOWN_TICKS;

    /** Blocks radius to scan for prey targets. */
    public static final ForgeConfigSpec.IntValue PREY_SCAN_RADIUS;

    /**
     * Percent chance (0–100) a temper 1–2 bear pursues small prey during a wander scan.
     * Gentle bears are reluctant hunters.
     */
    public static final ForgeConfigSpec.IntValue GENTLE_HUNT_PERCENT;

    /**
     * Percent chance (0–100) a temper 3+ bear pursues any prey during a wander scan.
     * Aggressive bears hunt readily.
     */
    public static final ForgeConfigSpec.IntValue AGGRESSIVE_HUNT_PERCENT;

    /** Ticks between mounted swipe attacks (lower = faster). */
    public static final ForgeConfigSpec.IntValue MOUNTED_ATTACK_COOLDOWN_TICKS;

    /**
     * Percent chance (0–100) that two nearby wild temper-4/5 adults trigger a standoff
     * during the ~10-second scan. Low values keep standoffs rare but memorable.
     */
    public static final ForgeConfigSpec.IntValue STANDOFF_PERCENT;

    // ── Territory & Den ───────────────────────────────────────────────────────

    /** Blocks from den/spawn a wild bear may freely roam (applies vanilla restrictTo). */
    public static final ForgeConfigSpec.IntValue HOME_RADIUS;

    /**
     * Blocks from den before a bear abandons an active chase and returns home.
     * Also the distance at which the daytime return-home goal activates.
     */
    public static final ForgeConfigSpec.IntValue ABANDON_CHASE_DIST;

    /** Percent chance (0–100) a wild bear navigates back to its den before sleeping. */
    public static final ForgeConfigSpec.IntValue DEN_RETURN_PERCENT;

    /** Blocks from den that wild cubs may stray before being nudged back. */
    public static final ForgeConfigSpec.IntValue CUB_DEN_WANDER_RADIUS;

    /**
     * Blocks from owner a honeyed temper-2 tamed bear is allowed to stray
     * before the tether goal kicks in and pulls it back.
     */
    public static final ForgeConfigSpec.IntValue HONEYED_TETHER_DIST;

    // ── Riding ────────────────────────────────────────────────────────────────

    /** Minimum ticks in a cooperative steering window for temper-2 riding. */
    public static final ForgeConfigSpec.IntValue STEER_COOP_MIN;
    /** Maximum ticks in a cooperative steering window for temper-2 riding. */
    public static final ForgeConfigSpec.IntValue STEER_COOP_MAX;
    /** Minimum ticks in a stubborn steering window for temper-2 riding. */
    public static final ForgeConfigSpec.IntValue STEER_STUB_MIN;
    /** Maximum ticks in a stubborn steering window for temper-2 riding. */
    public static final ForgeConfigSpec.IntValue STEER_STUB_MAX;

    // ── Grizzly Override ─────────────────────────────────────────────────────

    /**
     * Master switch. When true, Naturalist Brown Bears inherit Alex's Mobs Grizzly Bear
     * content via the subsettings below. All subsettings are ignored when this is false.
     * Requires Alex's Mobs to be loaded; the subsettings are no-ops if AM is absent.
     */
    public static final ForgeConfigSpec.BooleanValue OVERRIDE_GRIZZLY_WITH_BROWN;

    /**
     * When {@link #OVERRIDE_GRIZZLY_WITH_BROWN} is true, Brown Bears drop Alex's Mobs
     * {@code alexsmobs:bear_dust} on death (at the configured chance). Also, every
     * {@code naturalist:fur} drop (Bear or Lion) is replaced in place with
     * {@code alexsmobs:bear_fur} ("Beast Fur") — the same item shearing a live bear yields.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_OVERRIDDEN_DROPS;

    /**
     * Drop chance for {@code alexsmobs:bear_dust} on Brown Bear death, matching
     * Alex's Mobs' formula ({@code looting_multiplier} equals the base chance).
     * 0.01 = 1% (AM default). Set to 0 to disable the bear_dust drop entirely.
     */
    public static final ForgeConfigSpec.DoubleValue BEAR_DUST_DROP_CHANCE;

    /**
     * When true and a Remnant Stars Starwell is active nearby: throwing
     * {@code alexsmobs:bear_dust} (Q-drop) consumes the item and immediately
     * ejects a ritual-reward falling star that spawns a Brown Bear Cub — skipping
     * all normal ritual logistics.
     * <p>NOTE: A built Starwell ritual structure must be active for this to trigger.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_BEAR_DUST_RITUAL;

    // ── Foraging ──────────────────────────────────────────────────────────────

    /** Blocks radius to search for dropped food/honey/berry items on the ground. */
    public static final ForgeConfigSpec.IntValue FORAGING_RADIUS;

    /** HP an adult bear heals from eating dropped fish/meat food items. */
    public static final ForgeConfigSpec.IntValue FOOD_HEAL_ADULT;

    /** HP healed from eating dropped berry items (all ages). */
    public static final ForgeConfigSpec.IntValue BERRY_HEAL;

    /**
     * Percent chance (0–100) that an adult who picks up food near a cub
     * delivers it to the cub instead of eating it.
     */
    public static final ForgeConfigSpec.IntValue CUB_FEED_PERCENT;

    /** HP a cub heals when food is delivered to it by an adult. */
    public static final ForgeConfigSpec.IntValue CUB_HEAL_ON_FEED;

    /**
     * Percent chance (0–100), rolled every ~1 s while a bear is locked onto a combat target and
     * dropped honey/food is nearby, that it breaks off the fight to go eat that item instead.
     * This is the main way a hostile (temper 4+) bear — which otherwise always has a target — can
     * still be lured into eating honey and softened. Kept very low so break-offs are rare. 0 = never.
     */
    public static final ForgeConfigSpec.IntValue FORAGE_BREAKOFF_PERCENT;

    // ── Fishing / Water ───────────────────────────────────────────────────────

    /** Whether adult bears swim out and dive for fish, then carry the catch to land to eat. */
    public static final ForgeConfigSpec.BooleanValue ENABLE_WATER_HUNTING;

    /** Whether bears spray splash particles while wading/running across the water surface. */
    public static final ForgeConfigSpec.BooleanValue ENABLE_WATER_SPLASHES;

    /** Blocks radius an adult bear scans for fish in water to hunt. */
    public static final ForgeConfigSpec.IntValue FISH_HUNT_SCAN_RADIUS;

    /** Percent chance (0–100) that a bear commits to a live-fish dive when it spots one. */
    public static final ForgeConfigSpec.IntValue FISH_COMMIT_PERCENT;

    // ── Static initialiser ────────────────────────────────────────────────────

    static {
        BUILDER.comment("Master switch for the bear bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, bears created or loaded afterwards behave as plain",
                        "Naturalist bears (no BuildingBridges goals, taming, temper or riding) and no new bear dens generate.",
                        "Bears already in loaded chunks keep their current behaviour until they unload; dens already generated",
                        "stay in the world. Sub-settings are kept and apply again when switched back on.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Naturalist Bear settings added by BuildingBridges.").push("bear");

        ALLOW_ADULT_TAMING = BUILDER
                .comment("Allow adult bears to be tamed by throwing honey items on the ground.",
                        "When false, only bear cubs can be tamed.")
                .define("allowAdultTaming", false);

        DEN_RARITY = BUILDER
                .comment("Probability (0.0–1.0) that an eligible chunk attempts to place a bear den.",
                        "0.25 = roughly 1 in 4 forest/taiga chunks (default). 0.5 = doubles den frequency.",
                        "0.0 = no worldgen dens (runtime bear-spawn dens still occur). Requires new chunks.")
                .defineInRange("denRarity", 0.25, 0.0, 1.0);

        // Den placement & spawn hierarchy
        BUILDER.comment("Cave-search radius and spawn behaviour for the bear den system.").push("placement");

        DEN_SEARCH_CHUNKS = BUILDER
                .comment("Chunk radius to search for a suitable cave when a bear spawns.",
                        "3 = ~48-block radius (default). Higher covers more terrain but costs more on spawn.")
                .defineInRange("searchChunks", 3, 1, 8);

        DEN_NO_CAVE_SPAWN_PERCENT = BUILDER
                .comment("Percent chance (0–100) a bear is kept as a denless roamer when no cave is found.",
                        "The remaining % are discarded so bears cluster near dens. 25 = default",
                        "(25% kept as roamers, 75% rejected). 100 = never discard.")
                .defineInRange("noCaveSpawnPercent", 25, 0, 100);

        DEN_SPAWN_BIOMES = BUILDER
                .comment("Biomes where bear dens generate — the single control for BOTH worldgen den",
                        "placement and the runtime bear-spawn hierarchy. Use biome IDs (namespace:path)",
                        "or biome tags prefixed with # (#namespace:tag). Bears outside this list anchor",
                        "home to their spawn position (denless roamers).",
                        "Default: forest and taiga biome tags; Regions Unexplored forest/taiga biomes",
                        "are appended automatically when that mod is present.",
                        "NOTE: worldgen only attempts inside #buildingbridges:has_bear_den (a broad land",
                        "superset); to use a biome outside that tag, add it to the tag via a datapack.")
                .defineListAllowEmpty("denSpawnBiomes",
                        () -> {
                            List<String> biomes = new ArrayList<>(
                                    List.of("#minecraft:is_forest", "#minecraft:is_taiga"));
                            if (ModList.get().isLoaded("regions_unexplored")) {
                                biomes.addAll(List.of(
                                        "#forge:is_coniferous",
                                        "regions_unexplored:cold_boreal_taiga",
                                        "regions_unexplored:frozen_pine_taiga",
                                        "regions_unexplored:deciduous_forest",
                                        "regions_unexplored:cold_deciduous_forest",
                                        "regions_unexplored:autumnal_maple_forest",
                                        "regions_unexplored:maple_forest",
                                        "regions_unexplored:silver_birch_forest",
                                        "regions_unexplored:magnolia_woodland",
                                        "regions_unexplored:willow_forest",
                                        "regions_unexplored:temperate_grove",
                                        "regions_unexplored:alpha_grove"));
                            }
                            return biomes;
                        },
                        o -> o instanceof String);

        BUILDER.pop();

        // Den cave detection & decoration
        BUILDER.comment("Cave acceptance criteria and decoration. The entrance is carved open to",
                "4 wide × 5 tall automatically; only span limits and minimum volume are checked.").push("den");

        DEN_MAX_HSPAN = BUILDER
                .comment("Reject a cave whose horizontal span (X or Z extent) exceeds this many blocks.",
                        "Keeps out sprawling cave systems. 20 = default.")
                .defineInRange("maxHorizontalSpan", 20, 4, 48);

        DEN_MAX_VSPAN = BUILDER
                .comment("Reject a cave whose vertical span (Y extent) exceeds this many blocks.",
                        "Keeps dens shallow (roughly 3–4 Y) rather than deep shafts. 5 = default.")
                .defineInRange("maxVerticalSpan", 5, 2, 16);

        DEN_MIN_VOLUME = BUILDER
                .comment("Reject a cave with fewer than this many connected air blocks — too small.",
                        "8 = default.")
                .defineInRange("minAirVolume", 8, 1, 64);

        DEN_MOSS_PERCENT = BUILDER
                .comment("Percent chance (0–100) per stone wall block to become mossy stone.",
                        "Uses Regions Unexplored mossy_stone when present, else mossy cobblestone.",
                        "35 = default.")
                .defineInRange("mossPercent", 35, 0, 100);

        DEN_COBWEB_PERCENT = BUILDER
                .comment("Percent chance (0–100) per ceiling air block to grow a cobweb.",
                        "3 = default (very sparse). A hard cap also limits total cobwebs per den.",
                        "Raise for a spookier feel.")
                .defineInRange("cobwebPercent", 3, 0, 100);

        DEN_HOLLOW_LOG_PERCENT = BUILDER
                .comment("Percent chance (0–100) that a den gets a fallen hollow log at its mouth.",
                        "Uses a Quark hollow log when present, else a vanilla log. 50 = default.")
                .defineInRange("hollowLogPercent", 50, 0, 100);

        BUILDER.pop();

        // Den resident spawning
        BUILDER.comment("Resident bears spawned at a den the moment it generates, so every den is",
                "occupied. Requires Naturalist. up to maxAdults + maxCubs bears per den.").push("residents");

        DEN_SPAWN_RESIDENTS = BUILDER
                .comment("Spawn resident bear(s) when a den generates. False = dens generate empty.")
                .define("spawnDenResidents", true);

        DEN_MAX_ADULTS = BUILDER
                .comment("Maximum adult bears per den cluster (excludes cubs). 2 = default.")
                .defineInRange("maxAdults", 2, 1, 6);

        DEN_SECOND_ADULT_CHANCE = BUILDER
                .comment("1-in-N chance to add each adult beyond the first (stops at first miss).",
                        "3 = ~33% for a second adult (default).")
                .defineInRange("secondAdultChance", 3, 1, 20);

        DEN_MAX_CUBS = BUILDER
                .comment("Maximum cubs per den. The first cub is always guaranteed; additional cubs",
                        "are rolled with cubChancePercent. With maxAdults=2 and maxCubs=3 a den holds",
                        "up to 5 bears. 3 = default.")
                .defineInRange("maxCubs", 3, 1, 6);

        DEN_CUB_CHANCE = BUILDER
                .comment("Percent chance (0–100) per additional cub slot (beyond the guaranteed first).",
                        "50 = default.")
                .defineInRange("cubChancePercent", 50, 0, 100);

        BUILDER.pop();

        // Cobweb interaction (applies to ANY cobweb a bear walks through, not just den ones)
        BUILDER.comment("How bears interact with cobwebs (any cobweb, not only den ones).").push("cobweb");

        BEAR_COBWEB_SPEED_PERCENT = BUILDER
                .comment("Percent of normal movement speed a bear keeps while in a cobweb.",
                        "Vanilla mobs keep 25. 60 = default (bears push through more easily).",
                        "Higher = less slowdown; 100 = no slowdown.")
                .defineInRange("speedPercent", 60, 25, 100);

        BEAR_COBWEB_BREAK_TICKS = BUILDER
                .comment("Ticks a bear must be stuck in a cobweb before it can start breaking it.",
                        "40 = 2 s (default).")
                .defineInRange("breakAfterTicks", 40, 0, 200);

        BEAR_COBWEB_BREAK_CHANCE = BUILDER
                .comment("Percent chance (0–100) per tick — once past breakAfterTicks — that the bear",
                        "breaks the cobweb it is in. 15 = default (~7 more ticks on average). 0 = never break.")
                .defineInRange("breakChancePercent", 15, 0, 100);

        BUILDER.pop();

        // Taming
        BUILDER.comment("Taming settings.").push("taming");

        TAMING_CHANCE = BUILDER
                .comment("1-in-N chance to tame the bear per honey item consumed.",
                        "3 = 33% (default), 5 = 20%, 1 = guaranteed.")
                .defineInRange("tamingChance", 3, 1, 20);

        BUILDER.pop();

        // Shearing
        BUILDER.comment("Shearing settings — the other source of Beast Fur besides the",
                        "naturalist:fur death-drop replacement (see enableOverriddenDrops).")
                .push("shearing");

        SHEAR_ATTACK_PERCENT = BUILDER
                .comment("Percent chance (0–100) a wild bear attacks the player who sheared it,",
                        "once shearing is refused (temper 3+/Neutral and angrier). 40 = default.",
                        "Tamed bears never attack their shearer.")
                .defineInRange("shearAttackPercent", 40, 0, 100);

        BUILDER.pop();

        // Temper
        BUILDER.comment("Temper modifier settings.").push("temper");

        HONEYED_DURATION_TICKS = BUILDER
                .comment("Ticks IS_HONEYED companion window lasts after eating honey.",
                        "1800 = ~90 s at 20 tps (default).")
                .defineInRange("honeyedDurationTicks", 1800, 20, 72000);

        BERRIED_DURATION_TICKS = BUILDER
                .comment("Ticks IS_BERRIED window lasts for adult bears after eating berries.",
                        "2000 = ~100 s (default). Cubs always use a short fixed window.")
                .defineInRange("berriedDurationTicks", 2000, 20, 72000);

        HONEY_SOFTEN_PERCENT = BUILDER
                .comment("Percent chance (0–100) per honey item eaten to lower temper by 1.",
                        "75 = default.")
                .defineInRange("honeySoftenPercent", 75, 0, 100);

        BERRY_SOFTEN_PERCENT = BUILDER
                .comment("Percent chance (0–100) per berry item eaten to lower temper by 1.",
                        "33 = default.")
                .defineInRange("berrySoftenPercent", 33, 0, 100);

        TRIBUTE_MIN = BUILDER
                .comment("Minimum honey/berry tributes required to soften a temper-4 (Aggressive) bear.",
                        "A random threshold between tributeMin and tributeMax is chosen when the bear enters temper 4.")
                .defineInRange("tributeMin", 6, 1, 30);

        TRIBUTE_MAX = BUILDER
                .comment("Maximum honey/berry tributes required to soften a temper-4 (Aggressive) bear.",
                        "Must be >= tributeMin. If set equal to tributeMin the threshold is fixed.")
                .defineInRange("tributeMax", 10, 1, 50);

        ENRAGED_DURATION_TICKS = BUILDER
                .comment("Ticks before an Enraged (temper-5 locked) bear auto-unlocks.",
                        "72000 = 3 in-game days (default). Set to 0 to keep locked until manually calmed.")
                .defineInRange("enragedDurationTicks", 72000, 0, 1000000);

        WEAPON_RAISE_RANGE = BUILDER
                .comment("Blocks radius within which a sword/axe/shears-wielding player raises bear temper",
                        "every 3 s. 8 = default. 0 = disabled.")
                .defineInRange("weaponRaiseRange", 8, 0, 32);

        BUILDER.pop();

        // Combat
        BUILDER.comment("Combat settings.").push("combat");

        HUNT_COOLDOWN_TICKS = BUILDER
                .comment("Ticks after killing prey before the bear may hunt again.",
                        "6000 = ~5 min (default). 0 = no cooldown.")
                .defineInRange("huntCooldownTicks", 6000, 0, 72000);

        PREY_SCAN_RADIUS = BUILDER
                .comment("Blocks radius to scan for prey targets while wandering.",
                        "14 = default.")
                .defineInRange("preyScanRadius", 14, 4, 32);

        GENTLE_HUNT_PERCENT = BUILDER
                .comment("Percent chance (0–100) a temper 1–2 bear pursues small prey on a wander scan.",
                        "20 = default. Gentle bears are reluctant hunters.")
                .defineInRange("gentleHuntPercent", 20, 0, 100);

        AGGRESSIVE_HUNT_PERCENT = BUILDER
                .comment("Percent chance (0–100) a temper 3+ bear pursues any prey on a wander scan.",
                        "70 = default. Aggressive bears hunt readily.")
                .defineInRange("aggressiveHuntPercent", 70, 0, 100);

        MOUNTED_ATTACK_COOLDOWN_TICKS = BUILDER
                .comment("Ticks between mounted swipe attacks. Lower = faster attacks.",
                        "20 = 1 second (default).")
                .defineInRange("mountedAttackCooldownTicks", 20, 5, 200);

        STANDOFF_PERCENT = BUILDER
                .comment("Percent chance (0–100) that two nearby wild temper-4/5 adults with matching dominance",
                        "trigger a standoff each time the scan fires. 80 = default.")
                .defineInRange("standoffPercent", 80, 0, 100);

        BUILDER.pop();

        // Territory
        BUILDER.comment("Territory and den settings.").push("territory");

        HOME_RADIUS = BUILDER
                .comment("Blocks from den/spawn a wild bear may freely roam.",
                        "Applies Minecraft's built-in territory restriction. 50 = default.")
                .defineInRange("homeRadius", 50, 10, 256);

        ABANDON_CHASE_DIST = BUILDER
                .comment("Blocks from home before a bear abandons an active chase and returns.",
                        "Also the activation distance for the daytime return-home goal. 64 = default.")
                .defineInRange("abandonChaseDist", 64, 16, 256);

        DEN_RETURN_PERCENT = BUILDER
                .comment("Percent chance (0–100) a wild bear with a den navigates home before sleeping.",
                        "75 = default. The remaining 25% sleep wherever they stand.")
                .defineInRange("denReturnPercent", 75, 0, 100);

        CUB_DEN_WANDER_RADIUS = BUILDER
                .comment("Blocks from den that wild cubs may stray before being nudged back.",
                        "16 = default.")
                .defineInRange("cubDenWanderRadius", 16, 4, 64);

        HONEYED_TETHER_DIST = BUILDER
                .comment("Blocks from owner a honeyed temper-2 tamed bear may stray",
                        "before the tether goal pulls it back. 15 = default.")
                .defineInRange("honeyedTetherDist", 15, 4, 64);

        BUILDER.pop();

        // Riding
        BUILDER.comment("Riding / steering settings for temper-2 bears.").push("riding");

        STEER_COOP_MIN = BUILDER
                .comment("Minimum ticks in a cooperative (responsive) steering window. 40 = 2 s (default).")
                .defineInRange("steerCoopMin", 40, 5, 400);

        STEER_COOP_MAX = BUILDER
                .comment("Maximum ticks in a cooperative (responsive) steering window. 80 = 4 s (default).")
                .defineInRange("steerCoopMax", 80, 10, 800);

        STEER_STUB_MIN = BUILDER
                .comment("Minimum ticks in a stubborn (unresponsive) steering window. 20 = 1 s (default).")
                .defineInRange("steerStubMin", 20, 5, 200);

        STEER_STUB_MAX = BUILDER
                .comment("Maximum ticks in a stubborn (unresponsive) steering window. 40 = 2 s (default).")
                .defineInRange("steerStubMax", 40, 10, 400);

        BUILDER.pop();

        // Grizzly Override
        BUILDER.comment(
            "Alex's Mobs Grizzly Bear override settings.",
            "When overrideGrizzlyWithBrown = true, Naturalist Brown Bears inherit AM Grizzly Bear",
            "content. All subsettings below require the master switch to be true.",
            "Has no effect if Alex's Mobs is not loaded."
        ).push("grizzlyOverride");

        OVERRIDE_GRIZZLY_WITH_BROWN = BUILDER
                .comment(
                    "Master switch: Naturalist Brown Bears replace Alex's Mobs Grizzly Bears",
                    "in all override subsystems. Set false to disable all overrides.")
                .define("overrideGrizzlyWithBrown", true);

        ENABLE_OVERRIDDEN_DROPS = BUILDER
                .comment(
                    "Brown Bears drop Alex's Mobs bear_dust on death (at the configured chance).",
                    "Also replaces every naturalist:fur drop (Bear or Lion) with alexsmobs:bear_fur",
                    "(\"Beast Fur\") in place — the same item shearing a live bear yields.")
                .define("enableOverriddenDrops", true);

        BEAR_DUST_DROP_CHANCE = BUILDER
                .comment(
                    "Drop chance for alexsmobs:bear_dust on Brown Bear death.",
                    "0.01 = 1% (matches Alex's Mobs Grizzly default). Set to 0 to disable.",
                    "Looting multiplier equals the base chance, matching Alex's Mobs formula.")
                .defineInRange("bearDustDropChance", 0.01, 0.0, 1.0);

        ENABLE_BEAR_DUST_RITUAL = BUILDER
                .comment(
                    "When true: Q-dropping alexsmobs:bear_dust near an active Starwell ritual",
                    "consumes the item and immediately ejects a falling-star reward spawning",
                    "a Brown Bear Cub — skipping all normal ritual logistics.",
                    "NOTE: A built Remnant Stars Starwell must be active nearby to trigger.",
                    "NOTE: This feature requires the Remnant Stars content to be initialised",
                    "      (a Starwell structure must exist in the world).")
                .define("enableBearDustRitual", true);

        BUILDER.pop();

        // Foraging
        BUILDER.comment("Foraging and food settings.").push("foraging");

        FORAGING_RADIUS = BUILDER
                .comment("Blocks radius to search for dropped food, honey, and berry items.",
                        "10 = default.")
                .defineInRange("foragingRadius", 10, 2, 32);

        FOOD_HEAL_ADULT = BUILDER
                .comment("HP an adult bear heals from eating dropped fish/meat food items.",
                        "8 = default (4 hearts).")
                .defineInRange("foodHealAdult", 8, 0, 40);

        BERRY_HEAL = BUILDER
                .comment("HP healed from eating dropped berry items (all ages).",
                        "4 = default (2 hearts).")
                .defineInRange("berryHeal", 4, 0, 40);

        CUB_FEED_PERCENT = BUILDER
                .comment("Percent chance (0–100) that an adult picking up food near a cub",
                        "delivers it to the cub instead of eating it. 33 = default.")
                .defineInRange("cubFeedPercent", 33, 0, 100);

        CUB_HEAL_ON_FEED = BUILDER
                .comment("HP a cub heals when food is hand-delivered to it by an adult.",
                        "4 = default (2 hearts).")
                .defineInRange("cubHealOnFeed", 4, 0, 20);

        FORAGE_BREAKOFF_PERCENT = BUILDER
                .comment("Percent chance (0–100), rolled ~once per second while a bear has a combat",
                        "target AND dropped honey/food is within foraging range, that it abandons the",
                        "fight to eat that item. The main path for luring a hostile (temper 4+) bear —",
                        "which almost always has a target — into eating honey so it can soften.",
                        "2 = default (very rare). 0 = bears never break off combat to forage.")
                .defineInRange("forageBreakoffPercent", 2, 0, 100);

        BUILDER.pop();

        // Fishing / Water
        BUILDER.comment("Water hunting and splash settings.").push("fishing");

        ENABLE_WATER_HUNTING = BUILDER
                .comment("Allow adult bears to swim out and dive for fish in water, then carry the",
                        "catch back to land to eat it (the eat animation can't play underwater).",
                        "true = default.")
                .define("enableWaterHunting", true);

        ENABLE_WATER_SPLASHES = BUILDER
                .comment("Spray splash particles when a bear wades or runs across the water surface,",
                        "not just on the initial plunge. true = default.")
                .define("enableWaterSplashes", true);

        FISH_HUNT_SCAN_RADIUS = BUILDER
                .comment("Blocks radius an adult bear scans for fish in water to hunt. 8 = default.")
                .defineInRange("fishHuntScanRadius", 8, 4, 32);

        FISH_COMMIT_PERCENT = BUILDER
                .comment("Percent chance (0–100) that a bear commits to a live-fish dive when it",
                        "spots one. 0 = bears never fish; 100 = always commit.",
                        "10 = default (roughly 1-in-10 chance, rare opportunistic fishing).")
                .defineInRange("fishCommitPercent", 10, 0, 100);

        BUILDER.pop();

        BUILDER.pop(); // bear
        SPEC = BUILDER.build();
    }

    /**
     * True while the bear bridge is switched on. Fail-open: true until the config has loaded.
     * Bears latch this once at construction ({@code registerGoals}); den generation reads it at use time.
     */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }
}
