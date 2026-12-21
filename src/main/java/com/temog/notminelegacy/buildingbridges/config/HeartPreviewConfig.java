package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge CLIENT config for the Mediumcore heart-restore preview on the health bar (per-player preference, never synced).
 * Stored in {@code config/buildingbridges/heart-preview-client.toml}. Plain config class: no client imports, the accessor
 * never throws (default before load).
 */
public final class HeartPreviewConfig {

    private HeartPreviewConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;

    static {
        BUILDER.comment("Preview of the Mediumcore max health a held yellow/green heart would restore (client only, not synced).")
                .push("heartPreview");
        ENABLED = BUILDER
                .comment("Show the restorable heart containers, flashing, at the end of the health bar while holding a heart that restores Mediumcore max health.")
                .define("enabled", true);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static boolean enabled() {
        try {
            return ENABLED.get();
        } catch (Throwable t) {
            return true;
        }
    }
}
