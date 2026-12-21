package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Serene Seasons breaker and memo. LSO-free; read at use time only
 * (per player per temperature tick, a cached ConfigValue read).
 */
public final class LsoSereneSeasonsBreakerToggle {
    public static final String FILE = "buildingbridges/toggles/lso-serene-seasons-breaker.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("LSO: Serene Seasons breaker and memo").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Legendary Survival Overhaul's own Serene Seasons "
                        + "handling returns: one probe error permanently disables its seasonal features until restart. "
                        + "Leave on. Turning it off applies to new probes at once; a restart is recommended.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private LsoSereneSeasonsBreakerToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
