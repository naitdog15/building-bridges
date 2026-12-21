package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code naturalist-forest-dasher-mixed-blessings}. Pure Forge-common: no mod-specific or
 * client imports, so the gated mixin can reference it safely. Never read at mod construction; fail-open (on) while the
 * spec is not loaded.
 */
public final class ForestDasherToggle {
    public static final String FILE = "buildingbridges/toggles/naturalist-forest-dasher-mixed-blessings.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Naturalist Forest Dasher potions x Mixed Blessings Heightened Senses").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Naturalist's Forest Dasher potions give their own Speed and Weakness pair again instead of Heightened Senses. Takes effect immediately for potions used after the change; effects already applied run out normally.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private ForestDasherToggle() {}

    /** Server and integrated side: the local value. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Both sides (potion tooltips run on the client): the server value when connected to a remote server. */
    public static boolean onShared() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
