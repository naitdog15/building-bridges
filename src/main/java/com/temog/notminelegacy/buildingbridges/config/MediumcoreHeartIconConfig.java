package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/** CLIENT config: which other mods' hearts take the Mediumcore face. {@code config/buildingbridges/mediumcore-heart-icons-client.toml}. */
public final class MediumcoreHeartIconConfig {

    private MediumcoreHeartIconConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue VANILLA;
    public static final ForgeConfigSpec.BooleanValue MANTLE;
    public static final ForgeConfigSpec.BooleanValue BLEEDING;
    public static final ForgeConfigSpec.BooleanValue DESICCATED;
    public static final ForgeConfigSpec.BooleanValue LIFESHARD;
    public static final ForgeConfigSpec.BooleanValue BROKEN;
    public static final ForgeConfigSpec.BooleanValue TEMPORARY;

    static {
        BUILDER.push("icons");
        VANILLA = BUILDER.comment("Vanilla heart states: Mediumcore-style icons.").define("vanilla", true);
        MANTLE = BUILDER.comment("Mantle stacked hearts: Mediumcore-style icons.").define("mantle", true);
        BLEEDING = BUILDER.comment("Mixed Blessings bleeding hearts: Mediumcore-style icons.").define("bleeding", true);
        DESICCATED = BUILDER.comment("The Dunes desiccated hearts: Mediumcore-style icons.").define("desiccated", true);
        LIFESHARD = BUILDER.comment("Aether life shard hearts: Mediumcore-style icons.").define("lifeShard", true);
        BROKEN = BUILDER.comment("Legendary Survival broken hearts: Mediumcore-style icons.").define("broken", true);
        TEMPORARY = BUILDER.comment("Temporary heart icons: Mediumcore-style icons.").define("temporary", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static boolean on(ForgeConfigSpec.BooleanValue value) {
        try {
            return value.get();
        } catch (Throwable t) {
            return true;
        }
    }
}
