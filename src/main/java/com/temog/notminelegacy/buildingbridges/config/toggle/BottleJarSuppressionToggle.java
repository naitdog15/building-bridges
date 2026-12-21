package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Bottle and jar suppression bridge.
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from any gate site without loading an optional
 * partner mod. Values are read at use time, never at mod construction.
 */
public final class BottleJarSuppressionToggle {

    public static final String FILE = "buildingbridges/toggles/bottle-jar-suppression.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Bottle and jar suppression").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Buzzier Bees mob bottles work and show in creative and JEI again, and Naturalist fireflies can no longer be caught in Supplementaries jars. Interaction changes apply immediately; creative tabs and JEI update on their next rebuild or reload; the jar recipe and model overrides change after a restart.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private BottleJarSuppressionToggle() {}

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
