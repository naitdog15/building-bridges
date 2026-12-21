package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code naturalist-alligator-bridge}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class NaturalistAlligatorToggle {
    public static final String FILE = "buildingbridges/toggles/naturalist-alligator-bridge.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Naturalist alligator ecosystem bridge").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, alligators go back to Naturalist's own AI and bite (no grab, stun, taming, nest, bask or hunt goals) and bridge state is cleared. Alligators always keep the bridge water pathfinding. Takes effect on the next tick for live alligators.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private NaturalistAlligatorToggle() {}

    public static boolean onMirrored() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
