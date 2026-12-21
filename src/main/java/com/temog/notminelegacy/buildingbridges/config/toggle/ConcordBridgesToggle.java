package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Concord add-on bridges (Illager Invasion, It Takes a Pillage, Twilight goblins).
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class ConcordBridgesToggle {

    public static final String FILE = "buildingbridges/toggles/concord-bridges.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Concord chat and reputation bridges").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, the Illager Invasion, It Takes a Pillage and Twilight Forest goblin hooks into Concord are not registered, and reputation recording stops. Takes full effect after a restart.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private ConcordBridgesToggle() {}

    /** Server-side and single-JVM gate sites. Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
