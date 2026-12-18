package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for Ancient Electrum (Call of Yucatan x The Dunes).
 * Stored in {@code config/buildingbridges/call-of-yucatan-&-the-dunes-ancient-electrum.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Read once, when the data pack is added (before the world loads), so a change needs a game restart.
 */
public final class AncientElectrumConfig {
    private AncientElectrumConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        BUILDER.comment("Call of Yucatan's Ancient Gold becomes Ancient Electrum when The Dunes is installed.")
                .push("ancient_electrum");
        ENABLED = BUILDER
                .comment("On: Kukulkan's ritual transmutation turns an Electrum Ingot into an Ancient Ingot and an Electrum",
                        "Block into an Ancient Block (they took Gold before), the Ancient items are renamed Ancient Electrum,",
                        "and the Ancient Ingot no longer counts as a gold ingot in other mods' recipes (forge:ingots/gold).",
                        "Off: Call of Yucatan is left as it ships. Needs a restart.")
                .define("enabled", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
