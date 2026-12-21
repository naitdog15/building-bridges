package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the LSO freezing and nitrogen chill bridge. Deliberately LSO-free so the
 * handlers in {@code compat.lso} (which import LSO classes) can read it without the catalog ever
 * touching them. Read at use time only (every player tick; a cached ConfigValue read).
 */
public final class LsoFreezeNitrogenToggle {
    public static final String FILE = "buildingbridges/toggles/lso-freeze-nitrogen.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("LSO: Freezing and nitrogen chill").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Mixed Blessings Freezing and Create Nuclear "
                        + "nitrogen no longer feed Legendary Survival Overhaul's freeze timer and the Freezing hypothermia "
                        + "damage stops. Takes effect on the next player tick.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private LsoFreezeNitrogenToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
