package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Forge COMMON config for the Tinkers' Construct sky slime island height fix in the Aether.
 * Stored in {@code config/buildingbridges/tinkers-construct-&-aether-slime-islands.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges} only when both mods are loaded.
 */
public final class AetherSlimeIslandConfig {
    private AetherSlimeIslandConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.IntValue MIN_OFFSET;
    public static final ForgeConfigSpec.IntValue MAX_OFFSET;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> NOISE_SETTINGS;

    static {
        BUILDER.push("aether_slime_islands");
        ENABLED = BUILDER.comment(
                "When on, Tinkers' sky slime islands that generate in the Aether are placed at a fixed height band in open sky.",
                "Tinkers' own rule (lowest terrain height + 60..109, capped 20 below the terrain top) puts them inside Aether terrain and dungeons.",
                "When off, Tinkers' own height is used everywhere. Other dimensions are never changed.")
            .define("enabled", true);
        MIN_OFFSET = BUILDER.comment("Lowest base height of an island, in blocks ABOVE the top of the Aether terrain. The terrain top is the generator's depth:",
                "128 in the plain Aether, 144 with Aether Redux's island noise (on by default in this pack). Default 2 gives Y 130 plain, 146 with Redux.")
            .defineInRange("min_offset", 2, -64, 160);
        MAX_OFFSET = BUILDER.comment("Highest base height, in blocks above the terrain top. Islands are up to 13 blocks tall plus trees, and the Deep Aether Brass dungeon starts at Y 184.",
                "Default 7 gives Y 135 plain, 151 with Redux; with the tallest template (13) and sky tree (about 19) that ends at 183, under the Brass dungeon. If this is below min_offset the minimum is used.")
            .defineInRange("max_offset", 7, -64, 160);
        NOISE_SETTINGS = BUILDER.comment("Chunk generators using one of these noise settings count as the Aether.")
            .defineList("aether_noise_settings", List.of("aether:skylands"), o -> o instanceof String);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
