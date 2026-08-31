package com.temog.notminelegacy.buildingbridges.config;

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

    static {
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

        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static int containerFoodTicks() {
        return Math.min(CONTAINER_FOOD_TICKS.get(), TEMPORARY_CONTAINER_FOOD_TICK_CAP);
    }

    public static double containerOothecaChance() {
        return Math.max(CONTAINER_OOTHECA_CHANCE.get(), TEMPORARY_CONTAINER_OOTHECA_CHANCE_FLOOR);
    }
}
