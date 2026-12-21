package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code am-megafauna-behaviours}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class AmMegafaunaToggle {
    public static final String FILE = "buildingbridges/toggles/am-megafauna-behaviours.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Alex's Mobs megafauna behaviours").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, the rhino, elephant, kangaroo, bison, crocodile, caiman and blue jay behaviours added by Building Bridges stop (charge and melee rework, herd and calf defense, sleep, wallow, drinking, nest defense, jay teamwork) and Alex's Mobs behaves as it does without the bridge. Takes effect immediately; animals that were mid-sleep or stunned are woken.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private AmMegafaunaToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }
}
