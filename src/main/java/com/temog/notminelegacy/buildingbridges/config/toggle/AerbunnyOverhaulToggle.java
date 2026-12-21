package com.temog.notminelegacy.buildingbridges.config.toggle;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Master switch for the Aerbunny overhaul bridge (model, texture variants, physics, ambient sounds).
 *
 * <p>Vanilla and Forge types only, so it is safe to reference from mixin heads without loading Aether or
 * No Added Sugar. Values are read at use time, never at mod construction. This is checked in addition to
 * the existing No Added Sugar flag, which stays untouched.
 */
public final class AerbunnyOverhaulToggle {

    public static final String FILE = "buildingbridges/toggles/aerbunny-overhaul.toml";
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        b.comment("Aerbunny overhaul").push("master");
        ENABLED = b.comment("Master switch for the whole bridge. When off, Aerbunnies use the original Aether model, textures, "
                        + "jump, fall, float and ambient sounds. Takes effect immediately.")
                .define("enabled", true);
        b.pop();
        SPEC = b.build();
    }

    private AerbunnyOverhaulToggle() {}

    /** Server-side gate sites (physics, sounds). Fail-open (true) until the spec has loaded. */
    public static boolean on() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Gate sites that run on both sides (and client-physical ones): follows the server's value on multiplayer. */
    public static boolean onShared() {
        return BridgeFlags.isOnMirrored(FILE, SPEC, ENABLED);
    }
}
