package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.TaxTreeGiantCompatConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Catalog batch 09: Tax Tree Giant naturalization. Rows 28 and 29 of the inventory (bears and the End dragon fight)
 * are alias rows with the same id as their canonical rows; those bridges are defined by CatalogPart04, so nothing
 * is written for them here.
 */
public final class CatalogPart09 implements BridgeCatalogPart {

    private static final String FILE = "buildingbridges/tax-tree-giant-&-quark-&-regions-unexplored-trees.toml";
    private static final String[] TREES = {"birch", "cherry", "jungle", "oak", "palm", "snowy", "spruce", "yellow"};

    public CatalogPart09() {}

    @Override
    public void contribute(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(FILE);
        sink.store(ForgeSpecStore.of(FILE, () -> TaxTreeGiantCompatConfig.SPEC));

        BridgeDef.Builder b = BridgeDef.builder("tax-tree-giant-quark-regions-unexplored-trees")
                .name("Tax Tree Giant Tree Naturalization")
                .summary("Swaps unnatural blocks in Tax Tree Giant's giant trees (glass, wool, concrete, stone "
                        + "masonry) for matching wood and leaves, using a strictness tier you choose.")
                .group(BridgeGroup.WORLD)
                .requires("taxtg")
                .optional("quark", "regions_unexplored")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "taxtg_trees.enabled"), ApplyTiming.NEW_CHUNKS)
                        .withNote("Applies to giant trees generated after the change."))
                .timing(ApplyTiming.NEW_CHUNKS)
                .override(KeyOverride.at(store, "taxtg_trees.naturalizationTier")
                        .label("Naturalization tier")
                        .choices("ORGANIC", "WOODLAND", "NATURAL", "RUSTIC")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("ORGANIC replaces the most (Maximum: also lanterns, chains, ladders). "
                                + "WOODLAND is the default. NATURAL replaces glass, wool, concrete, terracotta and "
                                + "ore blocks. RUSTIC replaces the least (Minimum)."))
                .override(KeyOverride.at(store, "taxtg_trees.quark_compat.enabled")
                        .label("Use Quark block palette")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("Needs Quark; ignored when it is not installed."))
                .override(KeyOverride.at(store, "taxtg_trees.quark_compat.replacements")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("Each entry is namespace:from=namespace:to. Needs Quark to have any effect."))
                .override(KeyOverride.at(store, "taxtg_trees.regions_unexplored_compat.enabled")
                        .label("Use Regions Unexplored block palette")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("Needs Regions Unexplored; ignored when it is not installed."))
                .override(KeyOverride.at(store, "taxtg_trees.regions_unexplored_compat.replacements")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("Each entry is namespace:from=namespace:to. Needs Regions Unexplored to have any effect."));
        for (String tree : TREES) {
            b.override(KeyOverride.at(store, "taxtg_trees." + tree + ".enabled")
                    .timing(ApplyTiming.NEW_CHUNKS));
            b.override(KeyOverride.at(store, "taxtg_trees." + tree + ".replacements")
                    .timing(ApplyTiming.NEW_CHUNKS)
                    .note("Each entry is namespace:from=namespace:to. Unknown blocks are skipped. "
                            + "The tier can still skip an entry."));
        }
        sink.bridge(b
                .note("Tier order from least to most replaced: RUSTIC, NATURAL, WOODLAND, ORGANIC.")
                .note("Only chunks generated after a change are affected.")
                .lasting("Giant trees already generated stay naturalized", true, null)
                .icon("minecraft:oak_log")
                .build());
    }
}
