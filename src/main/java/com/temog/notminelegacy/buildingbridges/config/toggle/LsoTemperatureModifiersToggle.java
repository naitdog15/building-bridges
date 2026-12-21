package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code lso-temperature-modifiers}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class LsoTemperatureModifiersToggle {
    public static final String FILE = "buildingbridges/toggles/lso-temperature-modifiers.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("LSO: Dunes heatwave and irradium furnace modifiers").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, the Dunes heatwave and Irradium Furnace temperature modifiers add 0 degrees to Legendary Survival Overhaul (the modifiers stay registered; registration itself needs a restart to change). Takes effect on the next LSO temperature tick.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private LsoTemperatureModifiersToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
