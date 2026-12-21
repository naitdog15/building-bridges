package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Soap washing compat bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class SoapCompatToggle {

    public static final String FILE = "buildingbridges/toggles/soap-compat.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Soap washing compat").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Supplementaries soap no longer washes Alex's Mobs rainbow jelly, rhino horn potion or rainbow glass, or Naturalist bear states. Applies immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private SoapCompatToggle() {}

    /** Gate sites that run in this JVM's own scope. Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /**
     * Gate sites that run on both logical sides (the client of a remote server must follow the server's value,
     * not its own file). On a server or in a single-player JVM this is the same as {@link #on()}.
     */
    public static boolean onShared() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
