package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code quark-ender-watcher-stardust}. Pure Forge-common: no mod-specific or client
 * imports, so the gated mixin can reference it safely. Never read at mod construction; fail-open (on) while the spec
 * is not loaded.
 */
public final class EnderWatcherStardustToggle {
    public static final String FILE = "buildingbridges/toggles/quark-ender-watcher-stardust.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Quark Ender Watcher x Remnant Stars Stardust network").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, a watched Ender Watcher no longer feeds the watching player's position into an adjacent Stardust Current wire. Takes effect immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private EnderWatcherStardustToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
