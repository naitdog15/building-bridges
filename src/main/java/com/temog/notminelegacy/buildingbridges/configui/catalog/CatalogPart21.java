package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartConfig;
import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Catalog batch 21 (bridges missing from the inventory): Create Nuclear x ONMM weave, Mediumcore x Baubley heart
 * canisters, and the Naturalist / Twilight Forest / Particular fireflies.
 */
public final class CatalogPart21 implements BridgeCatalogPart {

    private static final String WEAVE_FILE = "buildingbridges/create-nuclear-&-onmm-weave.toml";
    private static final String HEARTS_FILE = "buildingbridges/mediumcore-&-baubley-heart-canisters.toml";
    private static final String FIREFLY_FILE = FireflyConfig.FILE;

    public CatalogPart21() {}

    @Override
    public void contribute(CatalogSink sink) {
        weave(sink);
        hearts(sink);
        fireflies(sink);
    }

    private static void weave(CatalogSink sink) {
        // Registered only when Create Nuclear and Oh No, More Meteors! are both loaded; otherwise the store reports
        // itself unavailable and the row shows "Unavailable".
        String store = ForgeSpecStore.idFor(WEAVE_FILE);
        sink.store(ForgeSpecStore.of(WEAVE_FILE, () -> NuclearWeaveConfig.SPEC));
        sink.bridge(BridgeDef.builder("create-nuclear-onmm-weave")
                .name("Veyrite reactor weave")
                .summary("Weaves Oh No, More Meteors! Veyrite, Rimerite and Cindrite into Create Nuclear's reactors "
                        + "and radiation: Veyrite rods, surges and leaks, carried Veyrite doses, fallout and damping.")
                .group(BridgeGroup.SURVIVAL)
                .requires("createnuclear", "ohnomoremeteors")
                .optional("enlightend")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "onmmWeave.enabled"), ApplyTiming.RESTART)
                        .withNote("The weave is set up once at game start, so turning it on or off needs a restart."))
                .timing(ApplyTiming.RESTART)
                .latch("create-nuclear-onmm-weave")
                // WeaveGate copies these into fields once at setup; the rest are read when used.
                .override(KeyOverride.at(store, "onmmWeave.carriedLow").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.carriedHigh").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.craftingCarry").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.creativeImmune").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.veyriteFade").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.surge").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.rimeriteNitroMultiplier").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.leak").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.fallout").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.gearAttunement").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.mobExposure").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.reignition").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.cindriteTarget").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.shelterDrain").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.drainBudget").timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(store, "onmmWeave.scanBudgetPerTick").timing(ApplyTiming.RESTART))
                .note("Most weave settings are read once at game start and need a restart. Radiation damping and "
                        + "amplifying, furnace overdrive and melt, bomb strengthening and the Cindrite instability "
                        + "amount, interval and filter are read when used.")
                .note("The Cindrite reignition parts also need Enlightend.")
                .icon("minecraft:amethyst_shard")
                .build());
    }

    private static void hearts(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(HEARTS_FILE);
        sink.store(ForgeSpecStore.of(HEARTS_FILE, () -> MediumcoreHeartConfig.SPEC));
        KeyRef enabled = KeyRef.of(store, "hearts.enabled");
        sink.bridge(BridgeDef.builder("mediumcore-baubley-heart-canisters")
                .name("Heart canisters restore Mediumcore hearts")
                .summary("Eating Baubley heart canisters also restores max health that Mediumcore took away; "
                        + "anything beyond that becomes temporary hearts.")
                .group(BridgeGroup.SURVIVAL)
                .requires("mediumcore", "bhc")
                .scope(store)
                .master(MasterSpec.single(enabled, ApplyTiming.LIVE)
                        .withNote("Canisters eaten after the change follow it straight away."))
                .timing(ApplyTiming.LIVE)
                .mirror(enabled)
                .note("Turning it off also clears temporary hearts it granted, within half a second.")
                .lasting("Max health already restored stays restored", true, null)
                .icon("minecraft:golden_apple")
                .build());
    }

    private static void fireflies(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(FIREFLY_FILE);
        sink.store(ForgeSpecStore.of(FIREFLY_FILE, () -> FireflyConfig.SPEC));
        sink.bridge(BridgeDef.builder("naturalist-twilight-particular-fireflies")
                .name("Fireflies: Naturalist, Twilight Forest and Particular")
                .summary("Naturalist fireflies seed and light Twilight Forest firefly goo, leave Particular-style "
                        + "trails, place glow deposits and leave firefly bushes at night.")
                .group(BridgeGroup.CREATURES)
                .requires("naturalist")
                .optional("twilightforest", "particular", "supplementaries", "buzzier_bees", "quark", "vanillabackport")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("Each part also keeps its own on/off setting; the master does not change them, so turning it back on restores them.")
                .note("Off stops the goop seeder and habitat goal, the particle trail, glow goop placement, bush ejection and the night hide roll, and the goo block lights as in Twilight Forest alone. Fireflies already carrying the habitat goal stop using it at once.")
                .lasting("Glow goop deposits already placed stay in the world", true, null)
                .icon("minecraft:glow_berries")
                .build());
    }
}
