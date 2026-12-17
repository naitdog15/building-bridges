package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the shared thermal index hub (Legendary Survival Lite x Not Mine Legacy).
 * Stored in {@code config/buildingbridges/legendary-survival-lite-&-not-mine-legacy-thermal-index.toml}.
 * Registered by {@link com.temog.notminelegacy.buildingbridges.compat.thermalindex.ThermalIndexHub} only when both mods
 * are loaded, so the file does not appear otherwise.
 */
public final class ThermalIndexConfig {
    private ThermalIndexConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue NML;

    static {
        BUILDER.comment("Thermal index hub: lets Not Mine Legacy's ranged temperature scan ask Legendary Survival Lite's",
                "per-chunk index where its thermal sources are, instead of reading every cell of the scan cube.",
                "The answers are identical either way; this only changes how much work a scan does.",
                "The index itself is switched by Legendary Survival Lite's own [index] settings (off by default).")
                .push("compat").push("thermalindex");

        NML = BUILDER
                .comment("Register Not Mine Legacy's thermal sources in the shared index and hand its scan a candidate locator.",
                        "Takes effect at the next server start.")
                .define("nml", true);

        BUILDER.pop(2);
        SPEC = BUILDER.build();
    }
}
