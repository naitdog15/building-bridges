package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Quark hollow log storage bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class QuarkHollowLogStorageToggle {

    public static final String FILE = "buildingbridges/toggles/quark-hollow-log-storage.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Quark hollow log storage").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, blocks can no longer be placed into Quark hollow logs (taking stored items out with shears always still works). Applies immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private QuarkHollowLogStorageToggle() {}

    /** Server-side and single-JVM gate sites. Fail-open (true) until the spec has loaded. */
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
