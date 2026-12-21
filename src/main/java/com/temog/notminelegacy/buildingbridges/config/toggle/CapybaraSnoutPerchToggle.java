package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code capybara-snout-perch}. Vanilla and Forge types only. Never read at mod
 * construction; fail-open (on) while the spec is not loaded.
 */
public final class CapybaraSnoutPerchToggle {

    public static final String FILE = "buildingbridges/toggles/capybara-snout-perch.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Capybara snout perch").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, ducks that join the world no longer get the capybara snout perch goal. Ducks that already have the goal keep it until they are unloaded and loaded again. Applies to newly joined mobs only.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private CapybaraSnoutPerchToggle() {}

    /** Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
