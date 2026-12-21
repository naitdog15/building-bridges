package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Forge COMMON config for Alex's Mobs cockroach integration
 * (Alex's Mobs core + Naturalist lizard/snake predators).
 * Stored in {@code config/buildingbridges/alex-mobs-&-naturalist-cockroaches.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 */
public final class CockroachConfig {
    private static final int TEMPORARY_CONTAINER_FOOD_TICK_CAP = 200;
    private static final double TEMPORARY_CONTAINER_OOTHECA_CHANCE_FLOOR = 0.9D;

    private CockroachConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /** Master switch for the whole cockroach bridge; see {@link #bridgeEnabled()}. */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    public static final ForgeConfigSpec.IntValue CONTAINER_FOOD_TICKS;
    public static final ForgeConfigSpec.IntValue CONTAINER_NO_FOOD_EXIT_TICKS;
    public static final ForgeConfigSpec.DoubleValue CONTAINER_OPEN_EJECT_CHANCE;
    public static final ForgeConfigSpec.DoubleValue CONTAINER_OOTHECA_CHANCE;
    public static final ForgeConfigSpec.IntValue CONTAINER_MAINTENANCE_INTERVAL;
    public static final ForgeConfigSpec.IntValue CONTAINER_MAX_POPULATION;
    public static final ForgeConfigSpec.IntValue CONTAINER_HATCH_RESUME_POPULATION;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CONTAINER_FOOD_ITEMS;
    public static final ForgeConfigSpec.IntValue OOTHECA_MAX_LIGHT;
    public static final ForgeConfigSpec.IntValue OOTHECA_WATER_RADIUS;

    // --- cockroach-behaviours-2026-09-27 additions below (SCAFFOLD, plan §3.1) ---
    // Every key's comment states both the TEST default currently wired up and the intended
    // endgame value — the plan's own test-vs-endgame table. Endgame values are applied by hand
    // once the in-game test checklist (plan §6) passes; nothing here switches itself.

    public static final ForgeConfigSpec.BooleanValue BED_HIDING_ENABLED;
    public static final ForgeConfigSpec.DoubleValue BED_ENTRY_CHANCE;
    public static final ForgeConfigSpec.DoubleValue BED_IN_HIDE_CHANCE;
    public static final ForgeConfigSpec.DoubleValue BED_UNDER_SLEEP_EJECT_CHANCE;
    public static final ForgeConfigSpec.DoubleValue BED_IN_SLEEP_EJECT_CHANCE;
    public static final ForgeConfigSpec.IntValue BED_MAX_POPULATION;
    public static final ForgeConfigSpec.IntValue BED_HIDE_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue BED_HIDE_MAX_TICKS;

    public static final ForgeConfigSpec.BooleanValue THREAT_AVOIDANCE_ENABLED;
    public static final ForgeConfigSpec.DoubleValue IRON_GOLEM_AVOID_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue VILLAGER_AVOID_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue CAT_AVOID_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue HUNTING_CAT_AVOID_DISTANCE;

    public static final ForgeConfigSpec.BooleanValue CAT_HUNT_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CAT_HUNT_TAMED_CATS;
    public static final ForgeConfigSpec.IntValue CAT_HUNT_ROLL_INTERVAL;
    public static final ForgeConfigSpec.DoubleValue CAT_HUNT_SEARCH_RADIUS;
    public static final ForgeConfigSpec.IntValue CAT_HUNT_MAX_SESSION_TICKS;
    public static final ForgeConfigSpec.IntValue CAT_HUNT_MAX_CATCHES;
    public static final ForgeConfigSpec.IntValue CAT_HUNT_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue CAT_PLAY_HOLD_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue CAT_PLAY_HOLD_MAX_TICKS;
    public static final ForgeConfigSpec.IntValue CAT_PLAY_RELEASE_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue CAT_PLAY_RELEASE_MAX_TICKS;
    public static final ForgeConfigSpec.DoubleValue CAT_HUNT_ESCAPE_CHANCE;
    public static final ForgeConfigSpec.DoubleValue CAT_CATCH_DAMAGE;

    public static final ForgeConfigSpec.DoubleValue ALT_LOCOMOTION_SPEED_SCALE;
    public static final ForgeConfigSpec.IntValue ALT_WANDER_ROLL_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue ALT_WANDER_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.BooleanValue ALT_WANDER_REQUIRE_WALK_ADVANTAGE;
    public static final ForgeConfigSpec.IntValue ALT_WANDER_MAX_LOADED_ROACHES;

    public static final ForgeConfigSpec.BooleanValue FLIGHT_ENABLED;
    public static final ForgeConfigSpec.DoubleValue FLIGHT_CHANCE;
    public static final ForgeConfigSpec.DoubleValue FLIGHT_MIN_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue FLIGHT_MAX_DISTANCE;
    public static final ForgeConfigSpec.IntValue FLIGHT_MAX_TICKS;

    public static final ForgeConfigSpec.BooleanValue CLIMB_ENABLED;
    public static final ForgeConfigSpec.DoubleValue CLIMB_CHANCE;
    public static final ForgeConfigSpec.IntValue CLIMB_SEARCH_RADIUS;
    public static final ForgeConfigSpec.IntValue CLIMB_MIN_HEIGHT;
    public static final ForgeConfigSpec.IntValue CLIMB_MAX_HEIGHT;
    public static final ForgeConfigSpec.IntValue CLIMB_MAX_TICKS;
    public static final ForgeConfigSpec.IntValue CLIMB_PERCH_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue CLIMB_PERCH_MAX_TICKS;

    static {
        BUILDER.comment("Master switch for the whole cockroach bridge.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, cockroaches act as Alex's Mobs makes them:",
                        "no container camping, oothecae, bed hiding, threat avoidance, cat hunts, flying or wall climbing.",
                        "Container, ootheca and bed trackers that already hold cockroaches keep draining so nothing is lost.",
                        "Goals are installed when a cockroach is created, so cockroaches already loaded keep their",
                        "replaced goals until they unload; they simply stop using them. All other settings are kept.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Alex's Mobs cockroach integration settings.").push("cockroaches");

        CONTAINER_FOOD_TICKS = BUILDER
                .comment("Ticks a cockroach must camp inside a container before eating one edible item.",
                        "Temporary testing default is 200, or ten seconds.")
                .defineInRange("containerFoodTicks", 200, 20, 172800);

        CONTAINER_NO_FOOD_EXIT_TICKS = BUILDER
                .comment("Ticks a container-camping cockroach waits before exiting after no edible food remains.")
                .defineInRange("containerNoFoodExitTicks", 420, 20, 24000);

        CONTAINER_OPEN_EJECT_CHANCE = BUILDER
                .comment("Chance from 0.0 to 1.0 that opening a container ejects cockroaches camping inside.")
                .defineInRange("containerOpenEjectChance", 0.25D, 0.0D, 1.0D);

        CONTAINER_OOTHECA_CHANCE = BUILDER
                .comment("Chance from 0.0 to 1.0 that a food-fed adult cockroach drops an ootheca item after leaving a container.",
                        "Temporary testing default is 0.9.")
                .defineInRange("containerOothecaChance", 0.9D, 0.0D, 1.0D);

        CONTAINER_MAINTENANCE_INTERVAL = BUILDER
                .comment("Ticks between heavier container camp maintenance checks.",
                        "Higher values reduce overhead but delay detecting food changes.")
                .defineInRange("containerMaintenanceInterval", 100, 1, 200);

        CONTAINER_MAX_POPULATION = BUILDER
                .comment("Maximum cockroaches allowed to camp inside one storage container.",
                        "Double chests count as one storage container.")
                .defineInRange("containerMaxPopulation", 25, 1, 200);

        CONTAINER_HATCH_RESUME_POPULATION = BUILDER
                .comment("Container ootheca hatching pauses at the final tick until population drops below this value.")
                .defineInRange("containerHatchResumePopulation", 5, 0, 200);

        CONTAINER_FOOD_ITEMS = BUILDER
                .comment("Additional item IDs cockroaches treat as compatible container food.",
                        "Regular edible items and items in #buildingbridges:cockroach_container_foods are always valid.")
                .defineListAllowEmpty("containerFoodItems", List.of(
                        "minecraft:sugar",
                        "minecraft:melon_slice",
                        "minecraft:bread",
                        "minecraft:apple",
                        "minecraft:cookie"
                ), value -> value instanceof String string && ResourceLocation.tryParse(string) != null);

        OOTHECA_MAX_LIGHT = BUILDER
                .comment("Maximum block/sky light allowed at a cockroach ootheca laying site.")
                .defineInRange("oothecaMaxLight", 7, 0, 15);

        OOTHECA_WATER_RADIUS = BUILDER
                .comment("Required water search radius for ootheca laying sites.")
                .defineInRange("oothecaWaterRadius", 36, 0, 64);

        // cockroach-behaviours-2026-09-27 (plan §3.1): bed hiding, threat avoidance, cat hunt,
        // shared alt-locomotion (flight/climb) gating, flight and wall climb — each its own
        // sub-section so the generated TOML groups them the same way the plan's table does.

        BUILDER.push("beds");
        BED_HIDING_ENABLED = BUILDER
                .comment("Master switch for cockroaches hiding inside beds.")
                .define("bedHidingEnabled", true);
        BED_ENTRY_CHANCE = BUILDER
                .comment("Per-attempt chance a roach touching a hideable bed enters it.",
                        "Test default 0.5; intended endgame value 0.15.")
                .defineInRange("bedEntryChance", 0.5D, 0.0D, 1.0D);
        BED_IN_HIDE_CHANCE = BUILDER
                .comment("Chance a non-mattress, non-emergency, non-occupied entry hides IN (under the covers) rather than UNDER the bed.",
                        "Test and intended endgame value 0.35 (ratified).")
                .defineInRange("bedInHideChance", 0.35D, 0.0D, 1.0D);
        BED_UNDER_SLEEP_EJECT_CHANCE = BUILDER
                .comment("Chance an UNDER entry is released, rolled independently per roach, when someone sleeps in that bed.",
                        "Test and intended endgame value 0.2 (ratified).")
                .defineInRange("bedUnderSleepEjectChance", 0.2D, 0.0D, 1.0D);
        BED_IN_SLEEP_EJECT_CHANCE = BUILDER
                .comment("Chance an IN entry is released when someone sleeps in that bed.",
                        "Test and intended endgame value 1.0 = always (ratified).")
                .defineInRange("bedInSleepEjectChance", 1.0D, 0.0D, 1.0D);
        BED_MAX_POPULATION = BUILDER
                .comment("Maximum cockroaches allowed reserved into one bed (both halves combined).",
                        "Test and intended endgame value 6.")
                .defineInRange("bedMaxPopulation", 6, 1, 50);
        BED_HIDE_MIN_TICKS = BUILDER
                .comment("Minimum ticks a reserved roach dwells before the dwell-exit pass may release it.",
                        "Test default 600; intended endgame value 2400.",
                        "Clamped against bedHideMaxTicks at the use site (swapped if this exceeds it).")
                .defineInRange("bedHideMinTicks", 600, 20, 72000);
        BED_HIDE_MAX_TICKS = BUILDER
                .comment("Maximum ticks a reserved roach dwells before the dwell-exit pass releases it.",
                        "Test default 2400; intended endgame value 12000.")
                .defineInRange("bedHideMaxTicks", 2400, 20, 72000);
        BUILDER.pop();

        BUILDER.push("threats");
        THREAT_AVOIDANCE_ENABLED = BUILDER
                .comment("Master switch for the iron golem / villager / cat CockroachThreatAvoidGoal entries.")
                .define("threatAvoidanceEnabled", true);
        IRON_GOLEM_AVOID_DISTANCE = BUILDER
                .comment("Distance in blocks at which a roach starts avoiding a nearby Iron Golem.",
                        "Test and intended endgame value 12.")
                .defineInRange("ironGolemAvoidDistance", 12.0D, 1.0D, 32.0D);
        VILLAGER_AVOID_DISTANCE = BUILDER
                .comment("Distance in blocks at which a roach starts avoiding a nearby awake Villager.",
                        "Test and intended endgame value 6.")
                .defineInRange("villagerAvoidDistance", 6.0D, 1.0D, 32.0D);
        CAT_AVOID_DISTANCE = BUILDER
                .comment("Distance in blocks at which a roach starts avoiding a nearby Cat that is not currently hunting it.",
                        "Test and intended endgame value 8.")
                .defineInRange("catAvoidDistance", 8.0D, 1.0D, 32.0D);
        HUNTING_CAT_AVOID_DISTANCE = BUILDER
                .comment("Distance in blocks at which a roach starts avoiding a Cat that IS currently hunting it (priority 0).",
                        "Test and intended endgame value 12.")
                .defineInRange("huntingCatAvoidDistance", 12.0D, 1.0D, 32.0D);
        BUILDER.pop();

        BUILDER.push("catHunt");
        CAT_HUNT_ENABLED = BUILDER
                .comment("Master switch for the cat catch-and-play cockroach hunt.")
                .define("catHuntEnabled", true);
        CAT_HUNT_TAMED_CATS = BUILDER
                .comment("Whether tamed cats hunt cockroaches too, not just untamed ones (lead decision D6).",
                        "Test and intended endgame value true.")
                .define("catHuntTamedCats", true);
        CAT_HUNT_ROLL_INTERVAL = BUILDER
                .comment("A cat with nothing else to do rolls a 1-in-N chance to start hunting every tick this many ticks apart.",
                        "Test default 100; intended endgame value 1200.")
                .defineInRange("catHuntRollInterval", 100, 1, 100000);
        CAT_HUNT_SEARCH_RADIUS = BUILDER
                .comment("Radius in blocks a cat searches for a huntable cockroach.",
                        "Test and intended endgame value 10.")
                .defineInRange("catHuntSearchRadius", 10.0D, 2.0D, 32.0D);
        CAT_HUNT_MAX_SESSION_TICKS = BUILDER
                .comment("Maximum ticks a single hunt session (stalk through give-up) may run.",
                        "Test and intended endgame value 600.")
                .defineInRange("catHuntMaxSessionTicks", 600, 40, 6000);
        CAT_HUNT_MAX_CATCHES = BUILDER
                .comment("Maximum catches per session before the cat gives up after releasing.",
                        "Test and intended endgame value 4.")
                .defineInRange("catHuntMaxCatches", 4, 1, 20);
        CAT_HUNT_COOLDOWN_TICKS = BUILDER
                .comment("Ticks a cat waits after a session ends before it may start hunting again.",
                        "Test default 600; intended endgame value 6000.")
                .defineInRange("catHuntCooldownTicks", 600, 0, 72000);
        CAT_PLAY_HOLD_MIN_TICKS = BUILDER
                .comment("Minimum ticks a cat holds a caught roach in its mouth (HOLD phase).",
                        "Test and intended endgame value 40.")
                .defineInRange("catPlayHoldMinTicks", 40, 5, 400);
        CAT_PLAY_HOLD_MAX_TICKS = BUILDER
                .comment("Maximum ticks a cat holds a caught roach in its mouth (HOLD phase).",
                        "Test and intended endgame value 80.")
                .defineInRange("catPlayHoldMaxTicks", 80, 5, 400);
        CAT_PLAY_RELEASE_MIN_TICKS = BUILDER
                .comment("Minimum ticks a cat watches a released roach before stalking again (WATCH phase).",
                        "Test and intended endgame value 20.")
                .defineInRange("catPlayReleaseMinTicks", 20, 5, 400);
        CAT_PLAY_RELEASE_MAX_TICKS = BUILDER
                .comment("Maximum ticks a cat watches a released roach before stalking again (WATCH phase).",
                        "Test and intended endgame value 40.")
                .defineInRange("catPlayReleaseMaxTicks", 40, 5, 400);
        CAT_HUNT_ESCAPE_CHANCE = BUILDER
                .comment("Chance rolled every 20 ticks of a HOLD that the held roach escapes early.",
                        "Test and intended endgame value 0.10.")
                .defineInRange("catHuntEscapeChance", 0.10D, 0.0D, 1.0D);
        CAT_CATCH_DAMAGE = BUILDER
                .comment("Damage dealt to the roach on a catch (lead decision D7: a full-HP roach survives a 4-catch session).",
                        "Test and intended endgame value 1.0.")
                .defineInRange("catCatchDamage", 1.0D, 0.0D, 6.0D);
        BUILDER.pop();

        BUILDER.push("altLocomotion");
        ALT_LOCOMOTION_SPEED_SCALE = BUILDER
                .comment("Flight/climb speed as a fraction of plain walking speed (the shared -50% cap).",
                        "Test and intended endgame value 0.5.")
                .defineInRange("altLocomotionSpeedScale", 0.5D, 0.1D, 1.0D);
        ALT_WANDER_ROLL_INTERVAL_TICKS = BUILDER
                .comment("Ticks between an idle roach's own flight/climb roll attempts.",
                        "Test default 40; intended endgame value 200.")
                .defineInRange("altWanderRollIntervalTicks", 40, 1, 24000);
        ALT_WANDER_COOLDOWN_TICKS = BUILDER
                .comment("Ticks a roach waits after finishing (or aborting) a flight/climb wander before it may start another.",
                        "Test default 100; intended endgame value 1200.")
                .defineInRange("altWanderCooldownTicks", 100, 0, 72000);
        ALT_WANDER_REQUIRE_WALK_ADVANTAGE = BUILDER
                .comment("Whether a flight/climb target is rejected when walking there is at least as fast (plan §1 Cost model).",
                        "Test default false (any rolled target is used); intended endgame value true.")
                .define("altWanderRequireWalkAdvantage", false);
        ALT_WANDER_MAX_LOADED_ROACHES = BUILDER
                .comment("2026-09-27 fix pass (FD3): flight/climb may not START while more cockroaches than this are loaded in the level.",
                        "Replaces the old hard-coded swarm/exile veto (\">50\"); endgame 50 behaves identically to that.",
                        "Default 56 (user-set 2026-09-27).")
                .defineInRange("altWanderMaxLoadedRoaches", 56, 0, 4096);
        BUILDER.pop();

        BUILDER.push("flight");
        FLIGHT_ENABLED = BUILDER
                .comment("Master switch for the flight wander goal.")
                .define("flightEnabled", true);
        FLIGHT_CHANCE = BUILDER
                .comment("Per-roll chance an eligible idle roach starts flying.",
                        "Default 0.15 (user-lowered 2026-09-27); intended endgame value 0.02 (rare).")
                .defineInRange("flightChance", 0.15D, 0.0D, 1.0D);
        FLIGHT_MIN_DISTANCE = BUILDER
                .comment("Minimum horizontal distance in blocks for a sampled flight landing cell.",
                        "Test and intended endgame value 3.")
                .defineInRange("flightMinDistance", 3.0D, 1.0D, 24.0D);
        FLIGHT_MAX_DISTANCE = BUILDER
                .comment("Maximum horizontal distance in blocks for a sampled flight landing cell.",
                        "Test and intended endgame value 10.")
                .defineInRange("flightMaxDistance", 10.0D, 1.0D, 24.0D);
        FLIGHT_MAX_TICKS = BUILDER
                .comment("Maximum ticks a single flight (TAKEOFF through LAND) may run before it is forced to land or abort.",
                        "Test and intended endgame value 160.")
                .defineInRange("flightMaxTicks", 160, 20, 1200);
        BUILDER.pop();

        BUILDER.push("climb");
        CLIMB_ENABLED = BUILDER
                .comment("Master switch for the wall climb goal.")
                .define("climbEnabled", true);
        CLIMB_CHANCE = BUILDER
                .comment("Per-roll chance an eligible idle roach starts climbing.",
                        "2026-09-27 fix pass (FD2): test default raised 0.6 -> 1.0 so climb gets a fair share of alt-wander",
                        "starts against flight's own flightChance (0.15; flight is tried first on a tie, so about 15% flights /",
                        "85% climbs of alt starts in a room). Intended endgame value 0.05 (rare).")
                .defineInRange("climbChance", 1.0D, 0.0D, 1.0D);
        CLIMB_SEARCH_RADIUS = BUILDER
                .comment("Horizontal search radius in blocks for a climbable wall base.",
                        "Test and intended endgame value 6.")
                .defineInRange("climbSearchRadius", 6, 1, 16);
        CLIMB_MIN_HEIGHT = BUILDER
                .comment("Minimum wall height in blocks a roach will bother mantle-climbing (mantle climbs only —",
                        "a perch's own minimum run of 2 is fixed in code, not configurable).",
                        "Test and intended endgame value 2.")
                .defineInRange("climbMinHeight", 2, 1, 24);
        CLIMB_MAX_HEIGHT = BUILDER
                .comment("Maximum wall height in blocks a roach will attempt to climb — the mantle wall height cap",
                        "AND the perch feet-height cap (a perch may sit up to this high, even on a taller wall).",
                        "Test and intended endgame value 8.")
                .defineInRange("climbMaxHeight", 8, 1, 24);
        CLIMB_MAX_TICKS = BUILDER
                .comment("Maximum ticks a single ASCEND or DESCEND phase may run before it is dropped (that is how the",
                        "code applies it — per phase, not per whole climb; MANTLE and PERCH have their own separate caps).",
                        "Test and intended endgame value 240.")
                .defineInRange("climbMaxTicks", 240, 20, 2400);
        CLIMB_PERCH_MIN_TICKS = BUILDER
                .comment("2026-09-27 fix pass: minimum ticks a wall-perch climb holds still (with occasional shuffles)",
                        "before climbing back down. Code clamps climbPerchMaxTicks up to at least this if misconfigured below it.",
                        "Test default 60; intended endgame value 200.")
                .defineInRange("climbPerchMinTicks", 60, 1, 12000);
        CLIMB_PERCH_MAX_TICKS = BUILDER
                .comment("2026-09-27 fix pass: maximum ticks a wall-perch climb holds still before climbing back down.",
                        "Test default 200; intended endgame value 600.")
                .defineInRange("climbPerchMaxTicks", 200, 1, 12000);
        BUILDER.pop();

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static int containerFoodTicks() {
        return Math.min(CONTAINER_FOOD_TICKS.get(), TEMPORARY_CONTAINER_FOOD_TICK_CAP);
    }

    public static double containerOothecaChance() {
        return Math.max(CONTAINER_OOTHECA_CHANCE.get(), TEMPORARY_CONTAINER_OOTHECA_CHANCE_FLOOR);
    }

    /**
     * True while the bridge master is on. Fail-open: true before the config has loaded or if the
     * read fails. Read at use time only, never at mod construction.
     */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER_ENABLED);
    }
}
