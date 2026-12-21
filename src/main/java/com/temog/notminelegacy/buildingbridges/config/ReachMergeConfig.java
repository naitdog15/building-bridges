package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Deep Aether x Overdue Overhauls Reach merge bridge.
 * Stored in {@code config/buildingbridges/deep-aether-&-overdue-overhauls-reach.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Nothing here changes whether the bridge loads — that is decided by mod presence alone (see
 * {@link com.temog.notminelegacy.buildingbridges.compat.deepaether.ReachMergeGate}). These keys
 * only tune what a loaded bridge does. No key is read during construction: every read happens in
 * an event handler or a loot roll, long after the spec has loaded.
 */
public final class ReachMergeConfig {
    private ReachMergeConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue MAX_COMBINED_REACH_BONUS;
    public static final ForgeConfigSpec.BooleanValue REPLACE_LOOT_BOOKS;

    static {
        BUILDER.comment("Deep Aether x Overdue Overhauls: one Reach enchantment across tools and Aether gloves.")
                .push("reach_merge");

        ENABLED = BUILDER
                .comment("Master switch for the whole bridge: the block reach Reach gives on Aether gloves,",
                        "the combined tool + gloves cap below, and the loot-book swap. Off removes the reach",
                        "and the cap within half a second and stops the loot swap at once. Deep Aether's own",
                        "Gloves Block Reach keeps working either way. Overdue Overhauls' glove targeting is",
                        "registered at launch, so that part follows this value after a restart.")
                .define("enabled", true);

        MAX_COMBINED_REACH_BONUS = BUILDER
                .comment("Most extra block reach, in blocks, that the held tool and the worn gloves may add",
                        "together: the tool's own reach (Aether Valkyrie +3.5, Twilight Forest Giant +2.5),",
                        "Reach on the tool, and Reach or Deep Aether's Gloves Block Reach on the gloves.",
                        "Anything over this is trimmed off the GLOVES' share first, so the tool's own reach",
                        "is never reduced. Armor and Curios reach (Unsettling Kimono, Forgotten Hat, Ring of",
                        "Construction) is not counted and stacks on top. Attack range is unaffected: gloves",
                        "give none, and a tool's own cap is Overdue Overhauls' max_total_reach_bonus.")
                .defineInRange("maxCombinedReachBonus", 6.0D, 0.0D, 32.0D);

        REPLACE_LOOT_BOOKS = BUILDER
                .comment("When Deep Aether's Gloves Block Reach is rolled by an enchant_randomly loot function",
                        "(the Brass Dungeon treasure book), roll Overdue Overhauls' Reach instead. Books and",
                        "gloves that already carry the old enchantment are never touched.")
                .define("replaceLootBooks", true);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
