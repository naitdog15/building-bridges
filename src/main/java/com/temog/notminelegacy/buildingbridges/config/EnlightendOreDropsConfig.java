package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Enlightend ore-drop bridge.
 * Stored in {@code config/buildingbridges/enlightend-ore-drops.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Read at use time (loot rolls and block breaks), never during construction.
 */
public final class EnlightendOreDropsConfig {
    private EnlightendOreDropsConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ORE_EXPERIENCE;

    static {
        BUILDER.comment("Mining experience for Enlightend's Malachite Ore and Adamantite Node (Enlightend gives none).")
                .push("ore_drops");
        ORE_EXPERIENCE = BUILDER
                .comment("Malachite Ore (without Silk Touch) gives what vanilla Coal Ore gives (0 to 2).",
                        "Adamantite Node (without Silk Touch) gives what vanilla Nether Gold Ore gives (0 to 1).",
                        "Drops are not changed: Malachite Ore already drops its gem, and the node drops nuggets.")
                .define("oreExperience", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
