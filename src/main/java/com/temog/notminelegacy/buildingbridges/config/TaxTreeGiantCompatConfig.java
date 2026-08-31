package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Config for TaxTreeGiant tree naturalization.
 * Stored in {@code config/buildingbridges/tax-tree-giant-&-quark-&-regions-unexplored-trees.toml}.
 *
 * <p>Replaces unnatural blocks (stone masonry, glass, wool, concrete, functional blocks, etc.)
 * in TaxTreeGiant's giant tree structures with organic, biome-appropriate alternatives.
 *
 * <p><b>Naturalization Tiers</b> (naturalizationTier):
 * <ul>
 *   <li>ORGANIC  — Replace everything: lanterns, chains, ladders, tripwire all become organic.</li>
 *   <li>WOODLAND — Replace stone masonry, functional blocks, chains. (Default)</li>
 *   <li>NATURAL  — Replace glass, wool, concrete, terracotta, ore blocks, packed ice.</li>
 *   <li>RUSTIC   — Minimum: replace only glass, wool, concrete, glazed terracotta, ore blocks.</li>
 * </ul>
 *
 * <p><b>Vanilla Block Tier Reference</b> (blocks that are 'natural' at each tier):
 * <ul>
 *   <li>Tier 1 ORGANIC  — logs, leaves, moss, vines, dirt, grass, roots, mushrooms</li>
 *   <li>Tier 2 WOODLAND — + planks, slabs, stairs, fences, buttons (matching wood type)</li>
 *   <li>Tier 3 NATURAL  — + raw cobblestone, gravel, stone, granite, andesite, diorite</li>
 *   <li>Tier 4 RUSTIC   — + lanterns, chains, barrels, ladders (rustic functional items)</li>
 * </ul>
 */
public final class TaxTreeGiantCompatConfig {

    private TaxTreeGiantCompatConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    // ── Global ────────────────────────────────────────────────────────────────

    /** Master enable/disable for all TaxTreeGiant naturalization. */
    public static final ForgeConfigSpec.BooleanValue ENABLED;

    /**
     * Active naturalization tier. Controls how aggressively unnatural blocks are replaced.
     * Valid values: ORGANIC, WOODLAND, NATURAL, RUSTIC
     */
    public static final ForgeConfigSpec.ConfigValue<String> NATURALIZATION_TIER;

    // ── Per-tree toggles ──────────────────────────────────────────────────────

    public static final ForgeConfigSpec.BooleanValue BIRCH_ENABLED;
    public static final ForgeConfigSpec.BooleanValue CHERRY_ENABLED;
    public static final ForgeConfigSpec.BooleanValue JUNGLE_ENABLED;
    public static final ForgeConfigSpec.BooleanValue OAK_ENABLED;
    public static final ForgeConfigSpec.BooleanValue PALM_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SNOWY_ENABLED;
    public static final ForgeConfigSpec.BooleanValue SPRUCE_ENABLED;
    public static final ForgeConfigSpec.BooleanValue YELLOW_ENABLED;

    // ── Per-tree replacement lists ─────────────────────────────────────────────

    /** Format per entry: "namespace:from_block=namespace:to_block" */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BIRCH_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> CHERRY_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> JUNGLE_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> OAK_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PALM_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SNOWY_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> SPRUCE_REPLACEMENTS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> YELLOW_REPLACEMENTS;

    // ── Compat toggles + replacement lists ────────────────────────────────────

    public static final ForgeConfigSpec.BooleanValue QUARK_COMPAT_ENABLED;
    /** Overrides vanilla replacements for listed blocks when Quark is loaded. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> QUARK_REPLACEMENTS;

    public static final ForgeConfigSpec.BooleanValue RU_COMPAT_ENABLED;
    /** Overrides vanilla (and Quark) replacements for listed blocks when Regions Unexplored is loaded. */
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> RU_REPLACEMENTS;

    static {
        BUILDER.comment(
            "TaxTreeGiant Tree Naturalization — BuildingBridges",
            "Replaces unnatural blocks in TaxTreeGiant's giant tree structures with organic alternatives.",
            "All trees default to enabled. Requires TaxTreeGiant (taxtg) to be loaded.",
            "",
            "Naturalization Tiers (naturalizationTier):",
            "  ORGANIC  — Maximum: replace everything, including lanterns, chains, ladders, tripwire.",
            "  WOODLAND — Default: replace stone masonry, functional blocks (chests, smokers), chains.",
            "  NATURAL  — Moderate: replace glass, wool, concrete, terracotta, ore blocks, packed ice.",
            "  RUSTIC   — Minimum: replace only glass, wool, concrete, glazed terracotta, ore blocks.",
            "",
            "Vanilla Block Tier Reference — blocks considered 'natural' at each tier:",
            "  Tier 1 ORGANIC:  logs, leaves, moss, vines, dirt, grass, roots, mushrooms",
            "  Tier 2 WOODLAND: + planks, slabs, stairs, fences, buttons (same wood type as tree)",
            "  Tier 3 NATURAL:  + raw cobblestone, gravel, stone, granite, andesite, diorite",
            "  Tier 4 RUSTIC:   + lanterns, chains, barrels, ladders (rustic/functional items)",
            "",
            "Note on giant_pine_tree and giant_swamp_tree:",
            "  Both are fully organic — no unnatural blocks detected. No config section needed."
        ).push("taxtg_trees");

        ENABLED = BUILDER
            .comment("Master enable/disable for all TaxTreeGiant tree naturalization.")
            .define("enabled", true);

        NATURALIZATION_TIER = BUILDER
            .comment(
                "How aggressively to naturalize unnatural blocks.",
                "Valid values: ORGANIC, WOODLAND, NATURAL, RUSTIC",
                "Default: WOODLAND — replaces stone masonry, functional blocks, chains."
            )
            .define("naturalizationTier", "WOODLAND");

        // ── Giant Birch Tree ───────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Birch Tree.",
            "Unnatural blocks detected: bone_block, diorite, diorite_slab, diorite_stairs,",
            "  diorite_wall, green_stained_glass, lime_stained_glass.",
            "Tier markers: [ALWAYS] = replaced at every tier; [WOODLAND+] = WOODLAND and above."
        ).push("birch");

        BIRCH_ENABLED = BUILDER
            .comment("Enable naturalization for giant_birch_tree.")
            .define("enabled", true);

        BIRCH_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant birch tree. Format: \"namespace:from=namespace:to\"",
                " [ALWAYS]    green_stained_glass  → birch_leaves",
                " [ALWAYS]    lime_stained_glass   → birch_leaves",
                " [WOODLAND+] bone_block           → stripped_birch_log  (white-barked hollow trunk)",
                " [WOODLAND+] diorite              → birch_log",
                " [WOODLAND+] diorite_slab         → birch_slab  (shape/waterlogged preserved)",
                " [WOODLAND+] diorite_stairs       → birch_stairs  (facing/half preserved)",
                " [WOODLAND+] diorite_wall         → birch_fence"
            )
            .defineList("replacements", List.of(
                "minecraft:green_stained_glass=minecraft:birch_leaves",
                "minecraft:lime_stained_glass=minecraft:birch_leaves",
                "minecraft:bone_block=minecraft:stripped_birch_log",
                "minecraft:diorite=minecraft:birch_log",
                "minecraft:diorite_slab=minecraft:birch_slab",
                "minecraft:diorite_stairs=minecraft:birch_stairs",
                "minecraft:diorite_wall=minecraft:birch_fence"
            ), o -> o instanceof String);

        BUILDER.pop(); // birch

        // ── Giant Cherry Tree ──────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Cherry Tree.",
            "Unnatural blocks detected: andesite, andesite_slab, cobblestone, cobblestone_slab,",
            "  emerald_block, gravel, lantern, pink_glazed_terracotta, pink_stained_glass,",
            "  pink_wool, polished_andesite, polished_andesite_slab, stone, stone_slab."
        ).push("cherry");

        CHERRY_ENABLED = BUILDER
            .comment("Enable naturalization for giant_cherry_tree.")
            .define("enabled", true);

        CHERRY_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant cherry tree.",
                " [ALWAYS]    emerald_block          → moss_block",
                " [ALWAYS]    pink_glazed_terracotta → cherry_leaves",
                " [ALWAYS]    pink_stained_glass     → cherry_leaves",
                " [ALWAYS]    pink_wool              → cherry_leaves",
                " [NATURAL+]  gravel                 → dirt",
                " [WOODLAND+] andesite               → cherry_log",
                " [WOODLAND+] andesite_slab          → cherry_slab",
                " [WOODLAND+] cobblestone            → cherry_log",
                " [WOODLAND+] cobblestone_slab       → cherry_slab",
                " [WOODLAND+] polished_andesite      → stripped_cherry_log",
                " [WOODLAND+] polished_andesite_slab → cherry_slab",
                " [WOODLAND+] stone                  → cherry_log",
                " [WOODLAND+] stone_slab             → cherry_slab",
                " [ORGANIC]   lantern                → cherry_leaves"
            )
            .defineList("replacements", List.of(
                "minecraft:emerald_block=minecraft:moss_block",
                "minecraft:pink_glazed_terracotta=minecraft:cherry_leaves",
                "minecraft:pink_stained_glass=minecraft:cherry_leaves",
                "minecraft:pink_wool=minecraft:cherry_leaves",
                "minecraft:gravel=minecraft:dirt",
                "minecraft:andesite=minecraft:cherry_log",
                "minecraft:andesite_slab=minecraft:cherry_slab",
                "minecraft:cobblestone=minecraft:cherry_log",
                "minecraft:cobblestone_slab=minecraft:cherry_slab",
                "minecraft:polished_andesite=minecraft:stripped_cherry_log",
                "minecraft:polished_andesite_slab=minecraft:cherry_slab",
                "minecraft:stone=minecraft:cherry_log",
                "minecraft:stone_slab=minecraft:cherry_slab",
                "minecraft:lantern=minecraft:cherry_leaves"
            ), o -> o instanceof String);

        BUILDER.pop(); // cherry

        // ── Giant Jungle Tree ──────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Jungle Tree.",
            "Unnatural blocks detected: candle, chain, chest, crafting_table, damaged_anvil,",
            "  decorated_pot, lantern, smoker, stone, stonecutter."
        ).push("jungle");

        JUNGLE_ENABLED = BUILDER
            .comment("Enable naturalization for giant_jungle_tree.")
            .define("enabled", true);

        JUNGLE_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant jungle tree.",
                " [ALWAYS]    candle          → jungle_leaves",
                " [NATURAL+]  decorated_pot   → jungle_leaves",
                " [WOODLAND+] chain           → jungle_log",
                " [WOODLAND+] chest           → jungle_log",
                " [WOODLAND+] crafting_table  → jungle_planks",
                " [WOODLAND+] damaged_anvil   → jungle_log",
                " [WOODLAND+] smoker          → jungle_log",
                " [WOODLAND+] stone           → jungle_log",
                " [WOODLAND+] stonecutter     → jungle_log",
                " [ORGANIC]   lantern         → jungle_leaves"
            )
            .defineList("replacements", List.of(
                "minecraft:candle=minecraft:jungle_leaves",
                "minecraft:decorated_pot=minecraft:jungle_leaves",
                "minecraft:chain=minecraft:jungle_log",
                "minecraft:chest=minecraft:jungle_log",
                "minecraft:crafting_table=minecraft:jungle_planks",
                "minecraft:damaged_anvil=minecraft:jungle_log",
                "minecraft:smoker=minecraft:jungle_log",
                "minecraft:stone=minecraft:jungle_log",
                "minecraft:stonecutter=minecraft:jungle_log",
                "minecraft:lantern=minecraft:jungle_leaves"
            ), o -> o instanceof String);

        BUILDER.pop(); // jungle

        // ── Giant Oak Tree ─────────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Oak Tree.",
            "Unnatural blocks detected: chain, lantern, stone, stone_button, stone_slab,",
            "  stone_stairs, tripwire."
        ).push("oak");

        OAK_ENABLED = BUILDER
            .comment("Enable naturalization for giant_oak_tree.")
            .define("enabled", true);

        OAK_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant oak tree.",
                " [WOODLAND+] chain        → oak_log",
                " [WOODLAND+] stone        → oak_log",
                " [WOODLAND+] stone_button → oak_button  (face/facing preserved)",
                " [WOODLAND+] stone_slab   → oak_slab  (type/waterlogged preserved)",
                " [WOODLAND+] stone_stairs → oak_stairs  (facing/half/shape preserved)",
                " [ORGANIC]   lantern      → oak_leaves",
                " [ORGANIC]   tripwire     → air  (removes the trap wire)"
            )
            .defineList("replacements", List.of(
                "minecraft:chain=minecraft:oak_log",
                "minecraft:stone=minecraft:oak_log",
                "minecraft:stone_button=minecraft:oak_button",
                "minecraft:stone_slab=minecraft:oak_slab",
                "minecraft:stone_stairs=minecraft:oak_stairs",
                "minecraft:lantern=minecraft:oak_leaves",
                "minecraft:tripwire=minecraft:air"
            ), o -> o instanceof String);

        BUILDER.pop(); // oak

        // ── Giant Palm Tree ────────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Palm Tree.",
            "Unnatural blocks detected: brown_terracotta, lime_terracotta."
        ).push("palm");

        PALM_ENABLED = BUILDER
            .comment("Enable naturalization for giant_palm_tree.")
            .define("enabled", true);

        PALM_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant palm tree.",
                " [NATURAL+] brown_terracotta → jungle_log",
                " [NATURAL+] lime_terracotta  → jungle_leaves"
            )
            .defineList("replacements", List.of(
                "minecraft:brown_terracotta=minecraft:jungle_log",
                "minecraft:lime_terracotta=minecraft:jungle_leaves"
            ), o -> o instanceof String);

        BUILDER.pop(); // palm

        // ── Giant Snowy Tree ───────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Snowy Tree (full treehouse with wool, concrete, beds, smoker).",
            "Unnatural blocks detected: emerald_block, gray_terracotta, ladder,",
            "  light_blue_bed, light_blue_candle, light_blue_carpet, light_blue_concrete,",
            "  light_blue_stained_glass, light_blue_wool, packed_ice, potted_blue_orchid, smoker.",
            "Note: armor_stand is an entity (not a block) and cannot be removed via this config."
        ).push("snowy");

        SNOWY_ENABLED = BUILDER
            .comment("Enable naturalization for giant_snowy_tree.")
            .define("enabled", true);

        SNOWY_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant snowy tree.",
                " [ALWAYS]    emerald_block           → spruce_log",
                " [ALWAYS]    light_blue_bed          → spruce_planks",
                " [ALWAYS]    light_blue_candle       → air  (removes candle)",
                " [ALWAYS]    light_blue_carpet       → snow  (1-layer snow, fits snowy biome)",
                " [ALWAYS]    light_blue_concrete     → spruce_planks",
                " [ALWAYS]    light_blue_stained_glass→ spruce_leaves",
                " [ALWAYS]    light_blue_wool         → spruce_leaves",
                " [ALWAYS]    potted_blue_orchid      → air  (removes pot)",
                " [NATURAL+]  gray_terracotta         → spruce_planks",
                " [NATURAL+]  packed_ice              → snow_block",
                " [WOODLAND+] smoker                  → spruce_log",
                " [ORGANIC]   ladder                  → spruce_log"
            )
            .defineList("replacements", List.of(
                "minecraft:emerald_block=minecraft:spruce_log",
                "minecraft:light_blue_bed=minecraft:spruce_planks",
                "minecraft:light_blue_candle=minecraft:air",
                "minecraft:light_blue_carpet=minecraft:snow",
                "minecraft:light_blue_concrete=minecraft:spruce_planks",
                "minecraft:light_blue_stained_glass=minecraft:spruce_leaves",
                "minecraft:light_blue_wool=minecraft:spruce_leaves",
                "minecraft:potted_blue_orchid=minecraft:air",
                "minecraft:gray_terracotta=minecraft:spruce_planks",
                "minecraft:packed_ice=minecraft:snow_block",
                "minecraft:smoker=minecraft:spruce_log",
                "minecraft:ladder=minecraft:spruce_log"
            ), o -> o instanceof String);

        BUILDER.pop(); // snowy

        // ── Giant Spruce Tree ──────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Spruce Tree.",
            "Unnatural blocks detected: lantern (single hanging lantern)."
        ).push("spruce");

        SPRUCE_ENABLED = BUILDER
            .comment("Enable naturalization for giant_spruce_tree.")
            .define("enabled", true);

        SPRUCE_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant spruce tree.",
                " [ORGANIC] lantern → spruce_leaves"
            )
            .defineList("replacements", List.of(
                "minecraft:lantern=minecraft:spruce_leaves"
            ), o -> o instanceof String);

        BUILDER.pop(); // spruce

        // ── Giant Yellow Tree ──────────────────────────────────────────────────
        BUILDER.comment(
            "Giant Yellow Tree (Acacia-based, fantasy/autumn theme).",
            "Unnatural blocks detected: honeycomb_block, orange_stained_glass_pane,",
            "  orange_terracotta, yellow_concrete."
        ).push("yellow");

        YELLOW_ENABLED = BUILDER
            .comment("Enable naturalization for giant_yellow_tree.")
            .define("enabled", true);

        YELLOW_REPLACEMENTS = BUILDER
            .comment(
                "Block replacements for the giant yellow tree.",
                " [ALWAYS]   orange_stained_glass_pane → acacia_leaves",
                " [ALWAYS]   yellow_concrete           → acacia_log",
                " [NATURAL+] honeycomb_block           → acacia_log",
                " [NATURAL+] orange_terracotta         → acacia_log"
            )
            .defineList("replacements", List.of(
                "minecraft:orange_stained_glass_pane=minecraft:acacia_leaves",
                "minecraft:yellow_concrete=minecraft:acacia_log",
                "minecraft:honeycomb_block=minecraft:acacia_log",
                "minecraft:orange_terracotta=minecraft:acacia_log"
            ), o -> o instanceof String);

        BUILDER.pop(); // yellow

        // ── Quark Compatibility ────────────────────────────────────────────────
        BUILDER.comment(
            "Quark Compatibility",
            "When Quark is loaded and enabled, these replacements are applied IN ADDITION TO",
            "(and overriding) the per-tree vanilla replacements above.",
            "Uses Quark's richer natural block palette for superior visual results.",
            "Has no effect if Quark is not loaded."
        ).push("quark_compat");

        QUARK_COMPAT_ENABLED = BUILDER
            .comment("Enable Quark-specific block replacements. Requires Quark to be loaded.")
            .define("enabled", true);

        QUARK_REPLACEMENTS = BUILDER
            .comment(
                "Quark compat replacements. Format: \"namespace:from=namespace:to\"",
                "These override vanilla replacements for the same source block.",
                " Birch:  bone_block         → quark:hollow_birch_log (white hollow log is more natural)",
                " Cherry: andesite           → quark:limestone (natural sedimentary stone)",
                "         polished_andesite  → quark:limestone",
                "         cobblestone        → quark:cobblestone_bricks (better than plain cobble)"
            )
            .defineList("replacements", List.of(
                "minecraft:bone_block=quark:hollow_birch_log",
                "minecraft:andesite=quark:limestone",
                "minecraft:polished_andesite=quark:limestone",
                "minecraft:cobblestone=quark:cobblestone_bricks"
            ), o -> o instanceof String);

        BUILDER.pop(); // quark_compat

        // ── Regions Unexplored Compatibility ──────────────────────────────────
        BUILDER.comment(
            "Regions Unexplored Compatibility",
            "When Regions Unexplored is loaded and enabled, these replacements are applied IN ADDITION TO",
            "(and overriding) vanilla and Quark replacements. Uses RU's biome-specific wood types.",
            "Has no effect if Regions Unexplored is not loaded.",
            "",
            "Priority order (highest wins): RU compat > Quark compat > vanilla per-tree defaults."
        ).push("regions_unexplored_compat");

        RU_COMPAT_ENABLED = BUILDER
            .comment("Enable Regions Unexplored-specific replacements. Requires Regions Unexplored to be loaded.")
            .define("enabled", true);

        RU_REPLACEMENTS = BUILDER
            .comment(
                "Regions Unexplored compat replacements. Format: \"namespace:from=namespace:to\"",
                " Yellow: concrete/glass/terracotta → regions_unexplored:baobab_log/leaves",
                " Palm:   terracotta               → regions_unexplored:palm_log/leaves",
                " Cherry: pink wool/glass/terracotta→ regions_unexplored:magnolia_log/blue_magnolia_leaves",
                " Snowy:  wool/concrete/terracotta  → regions_unexplored:pine_log",
                " Birch:  bone_block               → regions_unexplored:maple_log"
            )
            .defineList("replacements", List.of(
                "minecraft:yellow_concrete=regions_unexplored:baobab_log",
                "minecraft:orange_terracotta=regions_unexplored:baobab_log",
                "minecraft:orange_stained_glass_pane=regions_unexplored:baobab_leaves",
                "minecraft:honeycomb_block=regions_unexplored:baobab_log",
                "minecraft:brown_terracotta=regions_unexplored:palm_log",
                "minecraft:lime_terracotta=regions_unexplored:palm_leaves",
                "minecraft:pink_wool=regions_unexplored:blue_magnolia_leaves",
                "minecraft:pink_stained_glass=regions_unexplored:blue_magnolia_leaves",
                "minecraft:pink_glazed_terracotta=regions_unexplored:magnolia_log",
                "minecraft:light_blue_wool=regions_unexplored:pine_log",
                "minecraft:light_blue_concrete=regions_unexplored:pine_log",
                "minecraft:gray_terracotta=regions_unexplored:pine_log",
                "minecraft:bone_block=regions_unexplored:maple_log"
            ), o -> o instanceof String);

        BUILDER.pop(); // regions_unexplored_compat

        BUILDER.pop(); // taxtg_trees
        SPEC = BUILDER.build();
    }
}
