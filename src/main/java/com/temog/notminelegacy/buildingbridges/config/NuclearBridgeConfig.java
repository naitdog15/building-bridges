package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Create Nuclear x Enlightend radiation merge.
 * Stored in {@code config/buildingbridges/create-nuclear-&-enlightend-radiation.toml}. Only read when both mods are
 * loaded, and only at use time.
 */
public final class NuclearBridgeConfig {
    private NuclearBridgeConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue ITEM_LOW;
    public static final ForgeConfigSpec.DoubleValue ITEM_MEDIUM;
    public static final ForgeConfigSpec.DoubleValue ITEM_HIGH;
    public static final ForgeConfigSpec.DoubleValue ITEM_EXTREME;
    public static final ForgeConfigSpec.DoubleValue BLOCK_DOSE_MULTIPLIER;
    public static final ForgeConfigSpec.BooleanValue SHIELDING;
    public static final ForgeConfigSpec.DoubleValue DEPLETED_IRRADIUM_RESISTANCE;
    public static final ForgeConfigSpec.DoubleValue HAZMAT_RESISTANCE;
    public static final ForgeConfigSpec.DoubleValue RESISTANCE_EFFECT;
    public static final ForgeConfigSpec.BooleanValue CREATIVE_IMMUNE;

    static {
        BUILDER.comment("Create Nuclear x Enlightend: one radiation system.",
                        "Irradium feeds Create Nuclear's Radiation effect; Enlightend's own dose meter, damage and overlays are off.",
                        "Needs both mods. Create Nuclear's enabled_item_radiation switch also turns irradium radiation off.")
                .push("nuclear_bridge");
        ENABLED = BUILDER
                .comment("false = each mod keeps its own separate radiation. Read at game start: restart after changing it.",
                        "A client follows the server's value for the radiation HUD once connected; the server decides the rest.",
                        "The Irradium names, the reactor rod types, the enriching recipe and the shared immunity tags",
                        "stay on whenever both mods are installed.")
                .define("enabled", true);
        BUILDER.comment("Radiation per carried item, by Enlightend item tag. Read at game start.",
                        "For scale: Create Nuclear's raw uranium is 3. By its defaults any amount gives Radiation I,",
                        "10 gives Radiation II and 25 gives Radiation III.")
                .push("carried_items");
        ITEM_LOW = BUILDER.defineInRange("lowRadioactive", 1.0D, 0.0D, 1000.0D);
        ITEM_MEDIUM = BUILDER.defineInRange("mediumRadioactive", 3.0D, 0.0D, 1000.0D);
        ITEM_HIGH = BUILDER.defineInRange("highRadioactive", 12.0D, 0.0D, 1000.0D);
        ITEM_EXTREME = BUILDER.defineInRange("extremeRadioactive", 50.0D, 0.0D, 1000.0D);
        BUILDER.pop();
        BLOCK_DOSE_MULTIPLIER = BUILDER
                .comment("Strength of placed irradium blocks and a fuelled Nuclear Furnace.",
                        "At 1.0 an Irradium Block gives Radiation I within 8 blocks and a fuelled furnace Radiation II at contact.")
                .defineInRange("placedBlockDoseMultiplier", 1.0D, 0.0D, 100.0D);
        SHIELDING = BUILDER
                .comment("Blocks between a source and a mob cut the dose: each block in #buildingbridges:radiation_shielding",
                        "cuts it to a quarter, each in #buildingbridges:radiation_shielding_weak to a half.",
                        "A dose under 1 is ignored, so two lead blocks stop a placed irradium block or furnace.")
                .define("lineOfSightShielding", true);
        DEPLETED_IRRADIUM_RESISTANCE = BUILDER
                .comment("Radiation Resistance granted near depleted irradium blocks (1.0 = immune).")
                .defineInRange("depletedIrradiumResistance", 0.3D, 0.0D, 1.0D);
        HAZMAT_RESISTANCE = BUILDER
                .comment("Radiation Resistance per Thermal hazmat piece (Create Nuclear's suit gives 0.25 per piece).")
                .defineInRange("thermalHazmatResistancePerPiece", 0.25D, 0.0D, 1.0D);
        RESISTANCE_EFFECT = BUILDER
                .comment("Radiation Resistance given by Enlightend's Radiation Resistance effect per level. Read at game start.")
                .defineInRange("enlightendResistanceEffect", 0.5D, 0.0D, 1.0D);
        CREATIVE_IMMUNE = BUILDER
                .comment("true = creative-mode players are immune to radiation, as they were to Enlightend's own.",
                        "false = Create Nuclear's rule: creative players are irradiated like anyone else. Read at game start.")
                .define("creativeImmune", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
