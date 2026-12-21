package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.CrowConfig;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import com.temog.notminelegacy.buildingbridges.config.NecklaceDrainConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import java.util.List;

/**
 * Batch 01: corpse crows, corpse flies, Illusionist Necklace drain.
 *
 * <p>Only config classes and ids are referenced here, never a gate or handler class. Every key is
 * server-side, so nothing is mirrored to clients.
 */
public final class CatalogPart01 implements BridgeCatalogPart {

    private static final String CROWS_FILE = "buildingbridges/alex-mobs-&-what-remains-corpse-crows.toml";
    private static final String FLIES_FILE = "buildingbridges/alex-mobs-&-what-remains-corpse-flies.toml";
    private static final String NECKLACE_FILE = "buildingbridges/wildscapes-illusionist-necklace.toml";

    public CatalogPart01() {}

    @Override
    public void contribute(CatalogSink sink) {
        crows(sink);
        flies(sink);
        necklace(sink);
    }

    private static void crows(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(CROWS_FILE);
        sink.store(ForgeSpecStore.of(CROWS_FILE, () -> CrowConfig.SPEC));
        sink.bridge(BridgeDef.builder("alex-mobs-what-remains-corpse-crows")
                .name("Corpse Crows")
                .summary("Crows steal from corpses and flee players or vultures.")
                .group(BridgeGroup.CREATURES)
                .requires("alexsmobs", "whatremains")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "crow.enableCorpseTheft"), ApplyTiming.LIVE))
                .override(KeyOverride.at(store, "crow.enableCorpseTheft").label("Crows steal from corpses"))
                .override(KeyOverride.at(store, "crow.presence.maxCrowsPerCorpse")
                        .note("0 stops crows engaging corpses; use the master switch to turn the bridge off. "
                                + "Raise the steal cooldown when raising this."))
                .override(KeyOverride.at(store, "crow.timing.stealCooldownTicks")
                        .note("Each crow has its own cooldown, so more crows steal proportionally faster."))
                .icon("minecraft:feather")
                .note("Turning this off returns crows to stock Alex's Mobs behaviour within a tick.")
                .build());
    }

    private static void flies(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(FLIES_FILE);
        sink.store(ForgeSpecStore.of(FLIES_FILE, () -> FlyConfig.SPEC));
        KeyRef min = KeyRef.of(store, "fly.spawnPlacement.minSpawnDistance");
        KeyRef max = KeyRef.of(store, "fly.spawnPlacement.maxSpawnDistance");
        sink.bridge(BridgeDef.builder("alex-mobs-what-remains-corpse-flies")
                .name("Corpse Flies")
                .summary("Flies spawn around decaying corpses and scatter when a vulture lands.")
                .group(BridgeGroup.CREATURES)
                .requires("alexsmobs", "whatremains")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .override(KeyOverride.at(store, "fly.enableFlyCorpseSpawning").label("Spawn flies near corpses")
                        .note("Only stops new flies appearing. The master switch stops the whole bridge."))
                .override(KeyOverride.at(store, "fly.vultureLandingScatter.vultureLandingScatterEnabled")
                        .label("Vultures scatter flies"))
                .override(KeyOverride.at(store, "fly.vultureLandingScatter.vultureLandingScatterRadius")
                        .note("Only used while vultures scatter flies is on."))
                .rule(CrossFieldRule.warn(
                        "Maximum spawn distance is below the minimum; the maximum is raised to the minimum while playing.",
                        v -> asDouble(v.get(max)) >= asDouble(v.get(min)), min, max))
                .icon("minecraft:rotten_flesh")
                .note("Turning this off stops new flies, vulture scatter and the fly corpse behaviour. "
                        + "Existing flies behave like stock Alex's Mobs flies.")
                .build());
    }

    private static void necklace(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(NECKLACE_FILE);
        // Spec is only registered when wildscapes is loaded; the bridge requires it, so the catalog core greys it out.
        sink.store(ForgeSpecStore.of(NECKLACE_FILE, () -> NecklaceDrainConfig.SPEC));
        // Section and key names contain spaces and capitals: build keys from explicit segments.
        KeyRef enabled = new KeyRef(store, List.of("Illusionist Necklace", "Enabled"));
        KeyRef base = new KeyRef(store, List.of("Illusionist Necklace", "Base Drain Per Second"));
        KeyRef max = new KeyRef(store, List.of("Illusionist Necklace", "Max Drain Per Second"));
        sink.bridge(BridgeDef.builder("wildscapes-illusionist-necklace")
                .name("Illusionist Necklace Drain")
                .summary("Staying invisible with the necklace wears it out faster over time.")
                .group(BridgeGroup.ITEMS)
                .requires("wildscapes")
                .scope(store)
                .master(MasterSpec.single(enabled, ApplyTiming.LIVE))
                .override(KeyOverride.at(base)
                        .note("Total per second including Wildscapes' own 1 per second; 1 means no extra drain."))
                .override(KeyOverride.at(max)
                        .note("Must be at least the base rate; a lower value is raised to the base rate while playing."))
                .rule(CrossFieldRule.warn(
                        "Max drain is below base drain; the max is raised to the base rate while playing.",
                        v -> asDouble(v.get(max)) >= asDouble(v.get(base)), base, max))
                .icon("minecraft:fermented_spider_eye")
                .note("Turning this off leaves only Wildscapes' own 1 durability per second.")
                .build());
    }

    private static double asDouble(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.NaN;
    }
}
