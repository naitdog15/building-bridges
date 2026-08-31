package com.temog.notminelegacy.buildingbridges.compat.taxtg;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.TaxTreeGiantCompatConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Utility class for TaxTreeGiant structure naturalization.
 *
 * <p>Responsibilities:
 * <ol>
 *   <li>Tracks the currently-placing TaxTreeGiant pool element RL via a {@link ThreadLocal}
 *       (set by {@code SinglePoolElementMixin}, read by {@code StructureTemplatePlaceMixin}).</li>
 *   <li>Builds and caches {@link TaxTreeNaturalizerProcessor} instances from config for each tree.</li>
 *   <li>Applies tier-based filtering so that the active {@code naturalizationTier} determines
 *       which source blocks are eligible for replacement.</li>
 * </ol>
 *
 * <h3>Tier Filtering</h3>
 * Source blocks are grouped into four cumulative sets:
 * <ul>
 *   <li>{@code ALWAYS} — replaced at every tier (glass, wool, concrete, ore blocks, furniture).</li>
 *   <li>{@code NATURAL+} — additionally replaced at NATURAL, WOODLAND, ORGANIC
 *       (terracotta, packed ice, honeycomb, decorated pot).</li>
 *   <li>{@code WOODLAND+} — additionally replaced at WOODLAND, ORGANIC (stone masonry, chain,
 *       functional blocks like chests/smokers, bone block).</li>
 *   <li>{@code ORGANIC} — only replaced at ORGANIC (lanterns, tripwire, ladder).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TaxTreeNaturalizer {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAXTG_NAMESPACE = "taxtg";

    // ── ThreadLocal RL tracking ───────────────────────────────────────────────

    private static final ThreadLocal<ResourceLocation> CURRENT_RL = new ThreadLocal<>();

    /** Called from {@code SinglePoolElementMixin} HEAD before placement. */
    public static void setCurrentRL(ResourceLocation rl) {
        CURRENT_RL.set(rl);
    }

    /** Called from {@code SinglePoolElementMixin} RETURN after placement. */
    public static void clearCurrentRL() {
        CURRENT_RL.remove();
    }

    /** @return the RL of the taxtg structure currently being placed, or {@code null}. */
    @Nullable
    public static ResourceLocation getCurrentRL() {
        return CURRENT_RL.get();
    }

    // ── Processor cache ───────────────────────────────────────────────────────

    /** Keyed by tree name ("birch", "cherry", etc.). Empty Optional = disabled/no replacements. */
    private static final Map<String, Optional<TaxTreeNaturalizerProcessor>> CACHE =
            new ConcurrentHashMap<>();

    /** Config-reload listener — invalidates the processor cache when settings change. */
    @SubscribeEvent
    public static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == TaxTreeGiantCompatConfig.SPEC) {
            CACHE.clear();
            LOGGER.debug("[BuildingBridges] TaxTreeGiant naturalization config reloaded — processor cache cleared");
        }
    }

    // ── Tier-based block category sets ────────────────────────────────────────

    /** Blocks replaced at ALL tiers (RUSTIC, NATURAL, WOODLAND, ORGANIC). */
    private static final Set<String> ALWAYS = Set.of(
        // Glass and glass panes
        "white_stained_glass", "orange_stained_glass", "magenta_stained_glass",
        "light_blue_stained_glass", "yellow_stained_glass", "lime_stained_glass",
        "pink_stained_glass", "gray_stained_glass", "light_gray_stained_glass",
        "cyan_stained_glass", "purple_stained_glass", "blue_stained_glass",
        "brown_stained_glass", "green_stained_glass", "red_stained_glass", "black_stained_glass",
        "white_stained_glass_pane", "orange_stained_glass_pane", "magenta_stained_glass_pane",
        "light_blue_stained_glass_pane", "yellow_stained_glass_pane", "lime_stained_glass_pane",
        "pink_stained_glass_pane", "gray_stained_glass_pane", "light_gray_stained_glass_pane",
        "cyan_stained_glass_pane", "purple_stained_glass_pane", "blue_stained_glass_pane",
        "brown_stained_glass_pane", "green_stained_glass_pane", "red_stained_glass_pane",
        "black_stained_glass_pane",
        // Wool
        "white_wool", "orange_wool", "magenta_wool", "light_blue_wool", "yellow_wool",
        "lime_wool", "pink_wool", "gray_wool", "light_gray_wool", "cyan_wool",
        "purple_wool", "blue_wool", "brown_wool", "green_wool", "red_wool", "black_wool",
        // Carpet
        "white_carpet", "orange_carpet", "magenta_carpet", "light_blue_carpet",
        "yellow_carpet", "lime_carpet", "pink_carpet", "gray_carpet", "light_gray_carpet",
        "cyan_carpet", "purple_carpet", "blue_carpet", "brown_carpet", "green_carpet",
        "red_carpet", "black_carpet",
        // Concrete
        "white_concrete", "orange_concrete", "magenta_concrete", "light_blue_concrete",
        "yellow_concrete", "lime_concrete", "pink_concrete", "gray_concrete",
        "light_gray_concrete", "cyan_concrete", "purple_concrete", "blue_concrete",
        "brown_concrete", "green_concrete", "red_concrete", "black_concrete",
        "white_concrete_powder", "orange_concrete_powder", "magenta_concrete_powder",
        "light_blue_concrete_powder", "yellow_concrete_powder", "lime_concrete_powder",
        "pink_concrete_powder", "gray_concrete_powder", "light_gray_concrete_powder",
        "cyan_concrete_powder", "purple_concrete_powder", "blue_concrete_powder",
        "brown_concrete_powder", "green_concrete_powder", "red_concrete_powder",
        "black_concrete_powder",
        // Glazed terracotta
        "white_glazed_terracotta", "orange_glazed_terracotta", "magenta_glazed_terracotta",
        "light_blue_glazed_terracotta", "yellow_glazed_terracotta", "lime_glazed_terracotta",
        "pink_glazed_terracotta", "gray_glazed_terracotta", "light_gray_glazed_terracotta",
        "cyan_glazed_terracotta", "purple_glazed_terracotta", "blue_glazed_terracotta",
        "brown_glazed_terracotta", "green_glazed_terracotta", "red_glazed_terracotta",
        "black_glazed_terracotta",
        // Ore/precious blocks (obviously unnatural in trees)
        "emerald_block", "diamond_block", "gold_block", "iron_block", "netherite_block",
        "lapis_block", "redstone_block",
        // Beds
        "white_bed", "orange_bed", "magenta_bed", "light_blue_bed", "yellow_bed",
        "lime_bed", "pink_bed", "gray_bed", "light_gray_bed", "cyan_bed",
        "purple_bed", "blue_bed", "brown_bed", "green_bed", "red_bed", "black_bed",
        // Candles (colored)
        "white_candle", "orange_candle", "magenta_candle", "light_blue_candle",
        "yellow_candle", "lime_candle", "pink_candle", "gray_candle", "light_gray_candle",
        "cyan_candle", "purple_candle", "blue_candle", "brown_candle", "green_candle",
        "red_candle", "black_candle", "candle",
        // Potted plants (placed decorations)
        "potted_acacia_sapling", "potted_azalea_bush", "potted_bamboo",
        "potted_birch_sapling", "potted_blue_orchid", "potted_brown_mushroom",
        "potted_cactus", "potted_cherry_sapling", "potted_cornflower",
        "potted_crimson_fungus", "potted_crimson_roots", "potted_dandelion",
        "potted_dark_oak_sapling", "potted_dead_bush", "potted_fern",
        "potted_flowering_azalea_bush", "potted_jungle_sapling", "potted_lily_of_the_valley",
        "potted_mangrove_propagule", "potted_oak_sapling", "potted_orange_tulip",
        "potted_oxeye_daisy", "potted_pink_tulip", "potted_poppy", "potted_red_mushroom",
        "potted_red_tulip", "potted_spruce_sapling", "potted_warped_fungus",
        "potted_warped_roots", "potted_white_tulip", "potted_wither_rose"
    );

    /** Additionally replaced at NATURAL, WOODLAND, and ORGANIC tiers. */
    private static final Set<String> NATURAL_EXTRA = Set.of(
        // Plain / colored terracotta (not glazed)
        "terracotta",
        "white_terracotta", "orange_terracotta", "magenta_terracotta", "light_blue_terracotta",
        "yellow_terracotta", "lime_terracotta", "pink_terracotta", "gray_terracotta",
        "light_gray_terracotta", "cyan_terracotta", "purple_terracotta", "blue_terracotta",
        "brown_terracotta", "green_terracotta", "red_terracotta", "black_terracotta",
        // Ice (crafted/anomalous)
        "packed_ice", "blue_ice",
        // Crafted honeycomb products
        "honeycomb_block",
        // Gravel (misplaced in shrine/structure context)
        "gravel",
        // Pottery
        "decorated_pot"
    );

    /** Additionally replaced at WOODLAND and ORGANIC tiers. */
    private static final Set<String> WOODLAND_EXTRA = Set.of(
        // Anomalous logs/organic
        "bone_block",
        // Stone masonry (crafted/cut stone variants)
        "stone", "stone_slab", "stone_stairs", "stone_button", "stone_wall",
        "smooth_stone", "smooth_stone_slab",
        "cobblestone", "cobblestone_slab", "cobblestone_stairs", "cobblestone_wall",
        "mossy_cobblestone", "mossy_cobblestone_slab", "mossy_cobblestone_stairs",
        "mossy_cobblestone_wall",
        "andesite", "andesite_slab", "andesite_stairs", "andesite_wall",
        "polished_andesite", "polished_andesite_slab",
        "diorite", "diorite_slab", "diorite_stairs", "diorite_wall",
        "polished_diorite", "polished_diorite_slab",
        "granite", "granite_slab", "granite_stairs", "granite_wall",
        "polished_granite", "polished_granite_slab",
        "stone_bricks", "stone_brick_slab", "stone_brick_stairs", "stone_brick_wall",
        "mossy_stone_bricks", "mossy_stone_brick_slab", "mossy_stone_brick_stairs",
        "mossy_stone_brick_wall",
        // Functional / crafted structures
        "chain", "chest", "trapped_chest", "barrel",
        "crafting_table", "damaged_anvil", "chipped_anvil", "anvil",
        "smoker", "blast_furnace", "furnace", "stonecutter", "grindstone",
        "cartography_table", "fletching_table", "loom", "smithing_table"
    );

    /** Additionally replaced ONLY at ORGANIC tier. */
    private static final Set<String> ORGANIC_EXTRA = Set.of(
        "lantern", "soul_lantern",
        "tripwire", "tripwire_hook",
        "ladder"
    );

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Builds (or retrieves from cache) the naturalization processor for the given taxtg template RL.
     *
     * @return processor to add to StructurePlaceSettings, or {@code null} if disabled/no entries.
     */
    @Nullable
    public static TaxTreeNaturalizerProcessor buildProcessor(ResourceLocation templateRL) {
        if (!TAXTG_NAMESPACE.equals(templateRL.getNamespace())) return null;
        if (!TaxTreeGiantCompatConfig.ENABLED.get()) return null;

        String treeName = extractTreeName(templateRL.getPath());
        if (treeName == null) return null;

        return CACHE.computeIfAbsent(treeName, TaxTreeNaturalizer::buildProcessorForTree)
                    .orElse(null);
    }

    // ── Internal ──────────────────────────────────────────────────────────────

    /** Extracts the tree identifier ("birch", "cherry", …) from the NBT path. */
    @Nullable
    private static String extractTreeName(String path) {
        // path is like "giant_birch_tree" or "giant_birch_tree_1"
        if (!path.startsWith("giant_")) return null;
        String without = path.substring("giant_".length()); // "birch_tree" or "birch_tree_1"
        // strip trailing "_tree" or "_tree_<n>"
        int treeIdx = without.indexOf("_tree");
        if (treeIdx < 0) return null;
        return without.substring(0, treeIdx); // "birch", "cherry", "jungle", etc.
    }

    private static Optional<TaxTreeNaturalizerProcessor> buildProcessorForTree(String treeName) {
        if (!isTreeEnabled(treeName)) return Optional.empty();

        NaturalizationTier tier = parseTier(TaxTreeGiantCompatConfig.NATURALIZATION_TIER.get());
        Map<Block, BlockState> map = new HashMap<>();

        // 1. Base vanilla replacements
        List<? extends String> baseList = getReplacementList(treeName);
        for (String entry : baseList) {
            parseAndAdd(entry, tier, map);
        }

        // 2. Quark compat overlay (overrides vanilla for same source block)
        if (TaxTreeGiantCompatConfig.QUARK_COMPAT_ENABLED.get()
                && ModList.get().isLoaded("quark")) {
            for (String entry : TaxTreeGiantCompatConfig.QUARK_REPLACEMENTS.get()) {
                parseAndAdd(entry, tier, map);
            }
        }

        // 3. Regions Unexplored compat overlay (highest priority)
        if (TaxTreeGiantCompatConfig.RU_COMPAT_ENABLED.get()
                && ModList.get().isLoaded("regions_unexplored")) {
            for (String entry : TaxTreeGiantCompatConfig.RU_REPLACEMENTS.get()) {
                parseAndAdd(entry, tier, map);
            }
        }

        if (map.isEmpty()) return Optional.empty();

        LOGGER.debug("[BuildingBridges] Built taxtg naturalization processor for '{}' tree ({} replacements, tier={})",
                treeName, map.size(), tier);
        return Optional.of(new TaxTreeNaturalizerProcessor(Collections.unmodifiableMap(map)));
    }

    /**
     * Parses an entry of the form {@code "namespace:from=namespace:to"} and, if the
     * source block passes the tier filter, adds it to {@code map}.
     */
    private static void parseAndAdd(String entry, NaturalizationTier tier,
            Map<Block, BlockState> map) {
        int eq = entry.indexOf('=');
        if (eq < 0) {
            LOGGER.warn("[BuildingBridges] Malformed taxtg replacement entry (no '='): {}", entry);
            return;
        }
        String fromStr = entry.substring(0, eq).trim();
        String toStr   = entry.substring(eq + 1).trim();

        ResourceLocation fromRL = parseRL(fromStr);
        ResourceLocation toRL   = parseRL(toStr);
        if (fromRL == null || toRL == null) {
            LOGGER.warn("[BuildingBridges] Malformed taxtg replacement entry (bad RL): {}", entry);
            return;
        }

        // Tier filter: check if this source block should be replaced at the current tier.
        // Only apply the filter for vanilla (minecraft:) source blocks — compat
        // replacements use the same source blocks, so the filter applies there too.
        if (!isTierEligible(fromRL.getPath(), tier)) return;

        Block fromBlock = ForgeRegistries.BLOCKS.getValue(fromRL);
        Block toBlock   = ForgeRegistries.BLOCKS.getValue(toRL);

        if (fromBlock == null || fromBlock == Blocks.AIR && !"air".equals(fromRL.getPath())) {
            LOGGER.warn("[BuildingBridges] Unknown source block in taxtg replacement: {}", fromStr);
            return;
        }
        if (toBlock == null) {
            LOGGER.warn("[BuildingBridges] Unknown target block in taxtg replacement: {}", toStr);
            return;
        }

        map.put(fromBlock, toBlock.defaultBlockState());
    }

    /**
     * Returns {@code true} if the source block (by its path, i.e. without namespace)
     * should be replaced at the given tier.
     *
     * <p>Tier hierarchy: RUSTIC (minimum) < NATURAL < WOODLAND < ORGANIC (maximum).
     * ALWAYS-tier blocks are replaced at every tier level.
     */
    private static boolean isTierEligible(String blockPath, NaturalizationTier tier) {
        if (ALWAYS.contains(blockPath))        return true;
        if (tier == NaturalizationTier.RUSTIC) return false;
        if (NATURAL_EXTRA.contains(blockPath)) return true;
        if (tier == NaturalizationTier.NATURAL) return false;
        if (WOODLAND_EXTRA.contains(blockPath)) return true;
        if (tier == NaturalizationTier.WOODLAND) return false;
        return ORGANIC_EXTRA.contains(blockPath); // ORGANIC tier
    }

    private static boolean isTreeEnabled(String treeName) {
        return switch (treeName) {
            case "birch"  -> TaxTreeGiantCompatConfig.BIRCH_ENABLED.get();
            case "cherry" -> TaxTreeGiantCompatConfig.CHERRY_ENABLED.get();
            case "jungle" -> TaxTreeGiantCompatConfig.JUNGLE_ENABLED.get();
            case "oak"    -> TaxTreeGiantCompatConfig.OAK_ENABLED.get();
            case "palm"   -> TaxTreeGiantCompatConfig.PALM_ENABLED.get();
            case "snowy"  -> TaxTreeGiantCompatConfig.SNOWY_ENABLED.get();
            case "spruce" -> TaxTreeGiantCompatConfig.SPRUCE_ENABLED.get();
            case "yellow" -> TaxTreeGiantCompatConfig.YELLOW_ENABLED.get();
            // pine and swamp are fully organic — no processor needed
            default       -> false;
        };
    }

    private static List<? extends String> getReplacementList(String treeName) {
        return switch (treeName) {
            case "birch"  -> TaxTreeGiantCompatConfig.BIRCH_REPLACEMENTS.get();
            case "cherry" -> TaxTreeGiantCompatConfig.CHERRY_REPLACEMENTS.get();
            case "jungle" -> TaxTreeGiantCompatConfig.JUNGLE_REPLACEMENTS.get();
            case "oak"    -> TaxTreeGiantCompatConfig.OAK_REPLACEMENTS.get();
            case "palm"   -> TaxTreeGiantCompatConfig.PALM_REPLACEMENTS.get();
            case "snowy"  -> TaxTreeGiantCompatConfig.SNOWY_REPLACEMENTS.get();
            case "spruce" -> TaxTreeGiantCompatConfig.SPRUCE_REPLACEMENTS.get();
            case "yellow" -> TaxTreeGiantCompatConfig.YELLOW_REPLACEMENTS.get();
            default       -> List.of();
        };
    }

    private static NaturalizationTier parseTier(String value) {
        try {
            return NaturalizationTier.valueOf(value.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            LOGGER.warn("[BuildingBridges] Unknown naturalizationTier '{}', defaulting to WOODLAND", value);
            return NaturalizationTier.WOODLAND;
        }
    }

    @Nullable
    private static ResourceLocation parseRL(String value) {
        try {
            return new ResourceLocation(value);
        } catch (Exception e) {
            return null;
        }
    }

    private TaxTreeNaturalizer() {}

    /** The four naturalization tiers, from least to most aggressive. */
    public enum NaturalizationTier {
        RUSTIC, NATURAL, WOODLAND, ORGANIC
    }
}
