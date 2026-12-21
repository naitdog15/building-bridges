package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Nekoma dyes in Vanilla Backport bundle dyeing bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class NekomasBundleDyesToggle {

    public static final String FILE = "buildingbridges/toggles/nekomas-bundle-dyes.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Nekoma dyes in VB bundle dyeing").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Vanilla Backport's bundle dyeing ignores the Nekoma dyes and bundles, and its creative tab lists only its own bundles. Crafting applies immediately; the creative tab refreshes when it is next rebuilt (rejoining the world).")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private NekomasBundleDyesToggle() {}

    /** Server-side and single-JVM gate sites. Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Gate sites that also run on a remote server's client (creative tab): follows the server's value. */
    public static boolean onShared() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
