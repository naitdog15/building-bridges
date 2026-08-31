package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for Shiba wolf armor (Quark + VanillaBackport bridge).
 * Stored in {@code config/buildingbridges/quark-&-vanilla-backport-shiba-armor.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 */
public final class ShibaArmorConfig {

    private ShibaArmorConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public  static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue SHIBA_ARMOR_ENABLED;
    public static final ForgeConfigSpec.DoubleValue SHIBA_MENDING_SEARCH_RADIUS;

    static {
        BUILDER.comment("Wolf armor compatibility for Quark Shiba dogs (no-op when either Quark or VanillaBackport is absent).").push("shiba_armor");

        SHIBA_ARMOR_ENABLED = BUILDER
                .comment("Master toggle. When false, Shiba dogs cannot equip wolf armor.")
                .define("enable", true);

        SHIBA_MENDING_SEARCH_RADIUS = BUILDER
                .comment("Radius in blocks within which a tamed Shiba's armor can receive Mending XP",
                         "when its owner picks up an XP orb.",
                         "FALLBACK-ONLY: this key governs Shiba Mending radius ONLY when",
                         "overdueoverhauls is ABSENT (com.temog...buildingbridges.ShibaMendingFallbackHandler).",
                         "When overdueoverhauls IS installed, its own wolf_armor.mendingSearchRadius",
                         "setting is the single source of truth for ALL pet-armor Mending radius --",
                         "Shibas included -- and this value is not read at all; editing it with both",
                         "modules present will silently do nothing. Default: 16.0")
                .defineInRange("mendingSearchRadius", 16.0, 1.0, 128.0);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }
}
