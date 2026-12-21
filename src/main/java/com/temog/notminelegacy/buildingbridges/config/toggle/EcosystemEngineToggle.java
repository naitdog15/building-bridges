package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code ecosystem-engine}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class EcosystemEngineToggle {
    public static final String FILE = "buildingbridges/toggles/ecosystem-engine.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Ecosystem spec engine").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, every Building Bridges ecosystem behaviour (predation, fear, defense, scavenge, forage, nest, sleep, retaliation) stops: all spec lookups return nothing, so already attached goals go idle and mobs fall back to native AI. Takes effect immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private EcosystemEngineToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
