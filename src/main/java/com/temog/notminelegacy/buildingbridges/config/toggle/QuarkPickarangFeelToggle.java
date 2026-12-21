package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Quark Pickarang x Magic Boomerang feel bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class QuarkPickarangFeelToggle {

    public static final String FILE = "buildingbridges/toggles/quark-pickarang-feel.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Quark Pickarang x Magic Boomerang feel").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Quark's Pickarang goes back to its own instant throw: no charge-throw, no charge bar, no in-flight whoosh and no flight-feel edits. The Magic Boomerang sound override is applied at startup, so that part needs a restart.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private QuarkPickarangFeelToggle() {}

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
