package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Retired item hider bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class RetiredItemHiderToggle {

    public static final String FILE = "buildingbridges/toggles/retired-item-hider.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Retired item hider").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, retired items are listed in creative tabs and JEI again. Takes effect the next time the creative inventory or JEI reloads.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private RetiredItemHiderToggle() {}

    /** Gate sites that run in this JVM's own scope. Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
