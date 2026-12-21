package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the bridge {@code chest-variants} (variant mounted chests on donkeys, mules and capybaras).
 *
 * <p>Vanilla and Forge types only, so any gate site or client layer can reference it without loading an optional
 * partner mod. Never read at mod construction; fail-open (on) while the spec is not loaded.
 */
public final class ChestVariantsToggle {

    public static final String FILE = "buildingbridges/toggles/chest-variants.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Variant mounted chests").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, donkeys, mules and capybaras stop syncing and showing variant chest looks and capybaras stop accepting variant chest items (they fall back to their own mod's behaviour). Chest variants already stored on a capybara are kept and still drop as the variant item. Takes effect immediately; overlays already drawn are hidden immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private ChestVariantsToggle() {}

    /** Server-side and single-JVM gate sites. Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Client render gate: follows the server's value when connected to a remote server. */
    public static boolean onShared() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
