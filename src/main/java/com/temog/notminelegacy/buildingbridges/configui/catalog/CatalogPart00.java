package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.compat.aethercertus.AetherCertusConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.config.AncientElectrumConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.FileStoreSchema;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import com.temog.notminelegacy.buildingbridges.configui.store.PropertiesFileStore;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catalog part 00: Aether x AE2 Certus Ore, AE2 x Oh My Meteors (with Remnant Stars rites and ward), and
 * Ancient Electrum (Call of Yucatan x The Dunes). Bridge-side config classes are referenced only inside
 * {@link #contribute}; nothing here reads a value at construction.
 */
public final class CatalogPart00 implements BridgeCatalogPart {
    private static final String CERTUS_FILE = "buildingbridges-aether-certus-compat.properties";
    private static final String METEORS_FILE = "buildingbridges-meteors-compat.properties";
    private static final String ELECTRUM_FILE = "buildingbridges/call-of-yucatan-&-the-dunes-ancient-electrum.toml";
    private static final String DIM_ID_REGEX = "[a-z0-9_.-]+:[a-z0-9_./-]+";
    private static final String CRATER_ENTRY_REGEX = "(none|normal|lava|obsidian|water|snow|ice)(\\s*:\\s*[0-9]{1,9})?";

    public CatalogPart00() {}

    @Override
    public void contribute(CatalogSink sink) {
        certus(sink);
        meteors(sink);
        electrum(sink);
    }

    // ------------------------------------------------------------------ aether-certus

    private void certus(CatalogSink sink) {
        FileStoreSchema schema = FileStoreSchema.builder()
                .bool("enabled", true,
                        "Master switch for the holystone certus quartz ores (worldgen, loot, creative tab and JEI entries). "
                                + "false turns the whole module off.")
                .timing("enabled", ApplyTiming.RESTART)
                .onSaved(AetherCertusConfig::invalidate)
                .build();
        sink.store(PropertiesFileStore.of(CERTUS_FILE, schema));
        String store = "props:" + CERTUS_FILE;
        sink.bridge(BridgeDef.builder("aether-certus")
                .name("Aether x AE2 Certus Ore")
                .summary("Adds certus quartz ore to Aether holystone, so Applied Energistics 2 can be started inside "
                        + "the Aether. Turn it off to remove the ore generation and its loot.")
                .group(BridgeGroup.WORLD)
                .requires("ae2", "aether")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .icon("minecraft:amethyst_shard")
                .note("Needs both Applied Energistics 2 and The Aether. Off: no new certus ore in holystone, the ores leave "
                        + "the creative tab and JEI, and their loot override stops. Needs a restart.")
                .note("An old 'aether_certus.enabled=false' in the Dunes compat file is carried over once, only while "
                        + "this file has no 'enabled' key.")
                .lasting("Certus ore already generated in the Aether stays in existing chunks and can still be mined", true, null)
                .build());
    }

    // ------------------------------------------------------------------ meteors-ae2

    private void meteors(CatalogSink sink) {
        FileStoreSchema.Builder b = FileStoreSchema.builder();
        b.bool("enabled", true,
                "Master switch for the whole AE2 x Oh My Meteors compat (packs, Java hooks, meteor rites and the meteor ward). "
                        + "false turns it all off.");
        b.bool("stripFluixResearcherTrades", true,
                "Master switch for removing the Fluix Researcher's sky stone, press and meteorite compass trades, so those "
                        + "items only come from Oh My Meteors impacts. false keeps every Fluix Researcher trade; the three "
                        + "switches below only matter while this is true.");
        b.bool("stripSkyStoneTrade", true,
                "Remove the Fluix Researcher's sky stone block trade (needs stripFluixResearcherTrades=true).");
        b.bool("stripPressTrades", true,
                "Remove the Fluix Researcher's four processor press trades (needs stripFluixResearcherTrades=true).");
        b.bool("stripCompassTrade", true,
                "Remove the Fluix Researcher's meteorite compass trade (needs stripFluixResearcherTrades=true). The compass "
                        + "crafting recipe stays disabled by the compat data pack either way.");
        b.bool("cleanExistingVillagers", true,
                "Also remove the stripped trades from Fluix Researchers that already exist in a world. false only affects "
                        + "newly generated trades.");
        b.bool("ignoreVersionPin", false,
                "Diagnostics only. Silences the warning logged when Applied Energistics 2 or Oh My Meteors is not the "
                        + "expected version. Does not change gameplay.");
        b.bool("endGuardEnabled", true, "Cancel Oh My Meteors meteors that try to spawn in the End.");
        b.bool("blockPlaneSkyDust", true,
                "Stop the AE2 Annihilation Plane from generating sky dust by itself at build height, so sky dust stays "
                        + "tied to meteor impacts.");

        b.section("meteorRites", "Remnant Stars meteor rites (rituals that call a meteor down).");
        b.bool("meteorRites.enabled", true,
                "Master switch for the Remnant Stars meteor rites. false = the rites refuse to start (no offerings are taken).");
        b.intRange("meteorRites.size", 8, 1, 16, "Size of the meteor a rite calls down (1 to 16).");
        b.intRange("meteorRites.delayTicks", 60, 0, 1200,
                "Ticks between the answer-star being caught or fading and the meteor spawning (20 ticks = 1 second).");
        b.intRange("meteorRites.height", 60, 16, 256,
                "How many blocks above the landing point the meteor spawns. It falls straight down onto the point.");

        b.section("meteorWard", "Remnant Stars Sky Ward meteor hooks.");
        b.bool("meteorWard.enabled", true,
                "Master switch for the Sky Ward meteor hooks. false = meteors are never vetoed by a Sky Ward.");
        b.intRange("meteorWard.chestYieldPercent", 50, 0, 100,
                "Percent of a blocked meteor's yield that is put into the tribute chest. 0 = an empty chest.");
        b.intRange("meteorWard.sweepTicks", 20, 1, 200,
                "Ticks between sweeps of the meteors already in flight for ones heading into a ward.");

        b.bool("ae2VariantEnabled", true,
                "Master switch for the AE2 meteor variant (roll, landing hook, trail). false = every meteor behaves like "
                        + "plain Oh My Meteors.");
        b.doubleRange("ae2VariantChancePercent", 12.0, 0.0, 100.0,
                "Percent of eligible falling meteors that become Sky Stone (AE2) meteors. 0 disables rolling.");
        b.list("ae2VariantAllowedDimensions", List.of("minecraft:overworld"),
                "Dimension ids (the level key, not the dimension type) where meteors may become AE2 meteors. "
                        + "An empty list allows none.",
                e -> e.trim().matches(DIM_ID_REGEX));
        b.intRange("ae2VariantMinSize", 2, 1, 50, "Smallest Oh My Meteors size that can roll. Size 1 is too small for a site.");
        b.intRange("ae2VariantMaxSize", 20, 1, 50,
                "Largest Oh My Meteors size that can roll; also the size at which the site reaches its maximum radius.");
        b.doubleRange("ae2VariantMinRadius", 2.7, 2.65, 8.0,
                "Sky stone body radius at the smallest size. Below 2.65 the cube room is not sealed.");
        b.doubleRange("ae2VariantMaxRadius", 4.5, 2.65, 8.0, "Sky stone body radius at the largest size.");
        b.doubleRange("ae2VariantCraterCurve", 0.10, 0.02, 0.5,
                "Bowl steepness. AE2 uses 0.02 for its huge craters; larger means a smaller bowl.");
        b.doubleRange("ae2VariantFalloutOffset", 1.5, 0.0, 8.0, "Rubble ring scale. AE2 uses 5.");
        b.doubleRange("ae2VariantFalloutChancePercent", 25.0, 0.0, 100.0,
                "Chance in percent that a candidate cell in the rubble shell gets a block. AE2 uses 40.");
        b.doubleRange("ae2VariantPitChancePercent", 35.0, 0.0, 100.0,
                "Chance in percent that an exposed surface block near the bowl is pitted. AE2 uses 60.");
        b.doubleRange("ae2VariantPureCraterChancePercent", 10.0, 0.0, 100.0,
                "Chance in percent of a pure bowl with no slumping and no rubble.");
        b.string("ae2VariantCraterWeights", "normal:80,obsidian:20",
                "Weighted crater fill as name:weight pairs. Names: normal, obsidian, lava, water, snow, ice, none.",
                v -> validCraterWeights(v));
        b.doubleRange("ae2VariantCubeChancePercent", 100.0, 0.0, 100.0,
                "Chance in percent that the site contains the mysterious cube. The cube is the only press source.");
        b.bool("ae2VariantCertusFloor", true,
                "Certus floor with AE2's budding mix in the sealed room. false = plain sky stone floor.");
        b.doubleRange("ae2VariantBlastPower", 3.0, 0.0, 20.0,
                "Explosion strength used for the AE2 meteor's blast. 0 = keep Oh My Meteors' full blast for its size.");
        b.intRange("ae2VariantMaxChanges", 6000, 500, 50000,
                "Cap on total block writes per site. The bowl and the core are always written in full.");
        b.bool("ae2VariantRequireMeteorGriefing", false,
                "true = no AE2 site when Oh My Meteors meteor_griefing is false.");
        b.bool("ae2VariantTrailEnabled", true, "Violet and blue server-side particle wake on AE2 meteors while they fall.");
        b.intRange("ae2VariantTrailIntervalTicks", 2, 1, 10,
                "Ticks between trail emissions; particle counts scale with it.");
        b.bool("ae2VariantImpactFxEnabled", true, "Mineral particle burst and crystal sound at the impact.");
        b.doubleRange("ae2VariantSizeMult", 1.15, 0.25, 4.0,
                "Size multiplier applied once to a Sky Stone meteor when it is claimed.");
        b.doubleRange("ae2VariantSpeedMult", 0.8, 0.25, 4.0,
                "Fall speed multiplier of a Sky Stone meteor. Multiplies how much speed it gains every tick.");
        b.doubleRange("skyStoneTrickleChancePercent", 8.0, 0.0, 100.0,
                "Percent of stone-type blocks in a plain Oh My Meteors crater that turn into sky stone. 0 turns it off.");
        b.string("configRevision", "2", "Internal marker, never edited by hand.", v -> true);
        b.hidden("configRevision");

        // Everything is read at use time through the cached properties; the master and the pack-bound keys need a restart.
        for (String live : List.of("cleanExistingVillagers",
                "endGuardEnabled", "blockPlaneSkyDust", "meteorRites.enabled", "meteorRites.size", "meteorRites.delayTicks",
                "meteorRites.height", "meteorWard.enabled", "meteorWard.chestYieldPercent", "meteorWard.sweepTicks",
                "ae2VariantEnabled", "ae2VariantChancePercent", "ae2VariantAllowedDimensions", "ae2VariantMinSize",
                "ae2VariantMaxSize", "ae2VariantMinRadius", "ae2VariantMaxRadius", "ae2VariantCraterCurve",
                "ae2VariantFalloutOffset", "ae2VariantFalloutChancePercent", "ae2VariantPitChancePercent",
                "ae2VariantPureCraterChancePercent", "ae2VariantCraterWeights", "ae2VariantCubeChancePercent",
                "ae2VariantCertusFloor", "ae2VariantBlastPower", "ae2VariantMaxChanges",
                "ae2VariantRequireMeteorGriefing", "ae2VariantTrailEnabled", "ae2VariantTrailIntervalTicks",
                "ae2VariantImpactFxEnabled", "ae2VariantSizeMult", "ae2VariantSpeedMult", "skyStoneTrickleChancePercent")) {
            b.timing(live, ApplyTiming.LIVE);
        }
        b.timing("stripFluixResearcherTrades", ApplyTiming.RESTART); // also drives the compass hiding in creative and JEI
        b.timing("stripCompassTrade", ApplyTiming.RESTART);          // same, and the compass recipe pack
        b.timing("stripSkyStoneTrade", ApplyTiming.RESTART);         // trade filter edits shared pools; removed offers cannot be restored live
        b.timing("stripPressTrades", ApplyTiming.RESTART);           // same
        b.timing("ignoreVersionPin", ApplyTiming.RESTART);           // version check runs once per launch
        b.timing("enabled", ApplyTiming.RESTART);
        b.onSaved(MeteorsCompatConfig::invalidate);

        sink.store(PropertiesFileStore.of(METEORS_FILE, b.build()));
        String store = "props:" + METEORS_FILE;

        sink.bridge(BridgeDef.builder("meteors-ae2")
                .alias("meteors-compat")
                .name("Oh My Meteors x AE2 Meteors")
                .summary("Makes Applied Energistics 2 progression come from meteor impacts: some meteors become sky stone "
                        + "meteors, and Remnant Stars rites and the Sky Ward work with them.")
                .group(BridgeGroup.WORLD)
                .requires("ae2", "ohmymeteors")
                .optional("ohnomoremeteors", "remnantstars")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .icon("minecraft:fire_charge")
                .override(KeyOverride.at(store, "ae2VariantAllowedDimensions")
                        .label("AE2 meteor dimensions")
                        .note("One dimension id per entry, for example minecraft:overworld. No entry means no dimension."))
                .override(KeyOverride.at(store, "ae2VariantCraterWeights")
                        .label("Crater fill weights")
                        .note("Format name:weight,name:weight. Names: normal, obsidian, lava, water, snow, ice, none. "
                                + "If every weight is zero the default normal:80,obsidian:20 is used."))
                .override(KeyOverride.at(store, "ignoreVersionPin").label("Silence version warning"))
                .override(KeyOverride.at(store, "stripSkyStoneTrade").note("Only matters while the Fluix Researcher trade stripping is on."))
                .override(KeyOverride.at(store, "stripPressTrades").note("Only matters while the Fluix Researcher trade stripping is on."))
                .override(KeyOverride.at(store, "stripCompassTrade").note("Only matters while the Fluix Researcher trade stripping is on."))
                .override(KeyOverride.at(store, "cleanExistingVillagers").note("Only matters while the Fluix Researcher trade stripping is on."))
                .override(KeyOverride.at(store, "meteorRites.enabled")
                        .note("Needs Remnant Stars and Oh My Meteors. The bridge master above also stops the rites."))
                .override(KeyOverride.at(store, "meteorWard.enabled")
                        .note("Needs Remnant Stars and Oh My Meteors. The bridge master above also stops the ward."))
                .rule(CrossFieldRule.warn("Largest meteor size is below the smallest size; the largest is raised to match.",
                        m -> num(m, store, "ae2VariantMinSize") <= num(m, store, "ae2VariantMaxSize"),
                        KeyRef.of(store, "ae2VariantMinSize"), KeyRef.of(store, "ae2VariantMaxSize")))
                .rule(CrossFieldRule.warn("Largest radius is below the smallest radius; the largest is raised to match.",
                        m -> num(m, store, "ae2VariantMinRadius") <= num(m, store, "ae2VariantMaxRadius"),
                        KeyRef.of(store, "ae2VariantMinRadius"), KeyRef.of(store, "ae2VariantMaxRadius")))
                .note("Java hooks stop live; data packs and Sky Stone look need a restart.")
                .note("Sub-switches are never changed by the master, so turning the bridge back on restores them.")
                .note("Remnant Stars rites and the Sky Ward only need Remnant Stars and Oh My Meteors, not AE2.")
                .lasting("Fluix Researcher trades already removed from existing villagers are not restored", true, null)
                .lasting("Meteor sites and craters already generated stay in the world", true, null)
                .build());
    }

    private boolean validCraterWeights(Object v) {
        if (!(v instanceof String s)) {
            return false;
        }
        boolean any = false;
        for (String part : s.split(",")) {
            String t = part.trim().toLowerCase(Locale.ROOT);
            if (t.isEmpty()) {
                continue;
            }
            if (!t.matches(CRATER_ENTRY_REGEX)) {
                return false;
            }
            any = true;
        }
        return any;
    }

    private double num(Map<KeyRef, Object> m, String store, String key) {
        Object o = m.get(KeyRef.of(store, key));
        return o instanceof Number n ? n.doubleValue() : 0.0;
    }

    // ------------------------------------------------------------------ ancient electrum

    private void electrum(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(ELECTRUM_FILE);
        sink.store(ForgeSpecStore.of(ELECTRUM_FILE, () -> AncientElectrumConfig.SPEC));
        sink.bridge(BridgeDef.builder("call-of-yucatan-the-dunes-ancient-electrum")
                .name("Ancient Electrum (Call of Yucatan x The Dunes)")
                .summary("Call of Yucatan's Ancient Gold becomes Ancient Electrum when The Dunes is installed. "
                        + "A restart is needed after changing it.")
                .group(BridgeGroup.ITEMS)
                .requires("call_of_yucutan", "thedunes")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "ancient_electrum.enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .icon("minecraft:gold_ingot")
                .note("Off: Call of Yucatan ships unchanged (the ritual takes Gold again and the Ancient Ingot counts as gold).")
                .note("The data pack is added once at game start, so change this on the client and the server alike.")
                .lasting("Items already made through the electrum rite keep their item ids", true, null)
                .build());
    }
}
