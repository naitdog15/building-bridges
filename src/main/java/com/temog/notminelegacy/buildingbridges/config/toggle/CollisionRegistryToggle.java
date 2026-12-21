package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code collision-registry}. Pure Forge-common: no mod-specific or client imports, so the gated
 * classes can reference it safely. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class CollisionRegistryToggle {
    public static final String FILE = "buildingbridges/toggles/collision-registry.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Mob collision registry").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, no collision spec applies: native drops, sounds, spawns and advancements of the bridged mobs are left alone. Mobs already replaced, advancements already granted and drops already forwarded are not undone. Takes effect immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private CollisionRegistryToggle() {}

    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** For gate code that also runs on a client (sound mixins): follows the server's value in multiplayer. */
    public static boolean onMirrored() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
