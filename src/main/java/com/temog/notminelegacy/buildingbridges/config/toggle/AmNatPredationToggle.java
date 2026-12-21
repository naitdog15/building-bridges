package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code am-nat-predation}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class AmNatPredationToggle {
    public static final String FILE = "buildingbridges/toggles/am-nat-predation.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Alex's Mobs and Naturalist predation links").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, the extra prey and threat targets that Building Bridges adds to Alex's Mobs and Naturalist predators (and the bird, dragonfly and frog insect hunting goals) stop being used, so mobs keep only their native targets. Takes effect immediately, for mobs that already exist as well.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private AmNatPredationToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
