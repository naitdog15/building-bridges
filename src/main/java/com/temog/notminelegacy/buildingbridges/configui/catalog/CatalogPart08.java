package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;
import com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Batch 08: Nekoma's Fixed x Quark hollow logs, Create Nuclear x Enlightend radiation, Quark x Vanilla
 * Backport Shiba armor.
 *
 * <p>Only config classes and ids are referenced here, never a gate, mixin or partner-mod class. The
 * radiation spec is registered only when both partner mods are present; the store supplier is lazy and the
 * bridge requires both mods, so the catalog core never touches that spec without them.
 */
public final class CatalogPart08 implements BridgeCatalogPart {

    private static final String HOLLOW_FILE = "buildingbridges/nekomas-fixed-&-quark-hollow-logs.toml";
    private static final String NUCLEAR_FILE = "buildingbridges/create-nuclear-&-enlightend-radiation.toml";
    private static final String SHIBA_FILE = "buildingbridges/quark-&-vanilla-backport-shiba-armor.toml";

    public CatalogPart08() {}

    @Override
    public void contribute(CatalogSink sink) {
        hollowLogs(sink);
        nuclear(sink);
        shiba(sink);
    }

    private static void hollowLogs(CatalogSink sink) {
        String s = ForgeSpecStore.idFor(HOLLOW_FILE);
        sink.store(ForgeSpecStore.of(HOLLOW_FILE, () -> NekomasQuarkConfig.SPEC));
        sink.bridge(BridgeDef.builder("nekomas-fixed-quark-hollow-logs")
                .name("Nekoma's Fixed and Quark Hollow Logs")
                .summary("Makes Nekoma's Fixed hollow logs crawlable, unified with Quark's and climbable, "
                        + "plus termite and mangrove fixes.")
                .group(BridgeGroup.WORLD)
                .requires("nekomasfixed")
                .optional("quark", "vanillabackport")
                .scope(s)
                .master(MasterSpec.single(KeyRef.of(s, "master.enabled"), ApplyTiming.RESOURCE_RELOAD)
                        .withNote("Gameplay stops at once; the creative tab listing updates on the next resource reload (F3+T)."))
                // Crawl, climb, storage and the creative tab run on clients: they read these through the mirror.
                .mirrorToClients()
                .mirror(KeyRef.of(s, "hollow_logs.enableCrawl"))
                .mirror(KeyRef.of(s, "hollow_log_fixes.enableVerticalLadderClimb"))
                .mirror(KeyRef.of(s, "hollow_log_unify.unifyHollowLogs"))
                .mirror(KeyRef.of(s, "hollow_log_unify.hideQuarkHollowLogsFromCreative"))
                .mirror(KeyRef.of(s, "hollow_log_unify.nfDesignForQuarkHollowLogs"))
                .override(KeyOverride.at(s, "hollow_logs.enableCrawl")
                        .label("Crawl through Nekoma's Fixed hollow logs")
                        .timing(ApplyTiming.LIVE)
                        .note("Needs Nekoma's Fixed and Quark. Quark's own Hollow Logs settings still take precedence."))
                .override(KeyOverride.at(s, "hollow_log_unify.unifyHollowLogs")
                        .label("Unify with Quark's hollow logs")
                        .timing(ApplyTiming.LIVE)
                        .note("Needs Nekoma's Fixed and Quark. Section switch: the three options below only apply while "
                                + "this is on. Their values are kept either way."))
                .override(KeyOverride.at(s, "hollow_log_unify.hideQuarkHollowLogsFromCreative")
                        .label("Hide Quark's hollow logs from creative and JEI")
                        .timing(ApplyTiming.RESOURCE_RELOAD)
                        .note("Only changes the listing; placed logs keep working. Needs a resource reload (F3+T) or rejoin."))
                .override(KeyOverride.at(s, "hollow_log_unify.swapQuarkHollowWorldgen")
                        .label("Generate Nekoma's Fixed logs in Quark's fallen logs")
                        .timing(ApplyTiming.NEW_CHUNKS)
                        .note("Only affects chunks generated afterwards. Quark's Hollow Chance still sets how often."))
                .override(KeyOverride.at(s, "hollow_log_unify.nfDesignForQuarkHollowLogs")
                        .label("Let Quark hollow logs store blocks")
                        .timing(ApplyTiming.LIVE)
                        .note("Storing only: blocks already stored still work and can always be taken back out."))
                .override(KeyOverride.at(s, "hollow_log_fixes.fixMangroveTermiteMapping")
                        .label("Termites hollow mangrove logs")
                        .timing(ApplyTiming.LIVE))
                .override(KeyOverride.at(s, "hollow_log_fixes.dropStoredContentsOnBreak")
                        .label("Drop stored block when a hollow log is broken")
                        .timing(ApplyTiming.LIVE))
                .override(KeyOverride.at(s, "hollow_log_fixes.enableVerticalLadderClimb")
                        .label("Climb vertical hollow logs")
                        .timing(ApplyTiming.LIVE))
                .override(KeyOverride.at(s, "hollow_log_fixes.termitePaleOak")
                        .label("Termites hollow pale oak logs")
                        .timing(ApplyTiming.LIVE)
                        .note("Does nothing unless Vanilla Backport (pale oak) is installed."))
                .override(KeyOverride.at(s, "hollow_log_fixes.termiteQuarkWoods")
                        .label("Termites hollow Quark woods")
                        .timing(ApplyTiming.LIVE)
                        .note("Blossom, azalea and ancient logs. Does nothing without Quark."))
                .override(KeyOverride.at(s, "hollow_log_fixes.termiteNetherStems")
                        .label("Termites hollow crimson and warped stems")
                        .timing(ApplyTiming.LIVE))
                .note("The hollow log fixes need Nekoma's Fixed only; crawling and unification need Quark as well.")
                .note("Quark's recipe changes follow mod presence, not these settings.")
                .lasting("Quark's hollow-log recipes stay switched off by the built-in data pack", true, null)
                .lasting("Hollow logs already generated in the world keep the block they were given", true, null)
                .icon("minecraft:oak_log")
                .build());
    }

    private static void nuclear(CatalogSink sink) {
        String s = ForgeSpecStore.idFor(NUCLEAR_FILE);
        sink.store(ForgeSpecStore.of(NUCLEAR_FILE, () -> NuclearBridgeConfig.SPEC));
        sink.bridge(BridgeDef.builder("create-nuclear-enlightend-radiation")
                .name("Create Nuclear and Enlightend Radiation")
                .summary("Merges both mods into one radiation system with tunable doses, shielding and resistances.")
                .group(BridgeGroup.SURVIVAL)
                .requires("createnuclear", "enlightened_end")
                .scope(s)
                .master(MasterSpec.single(KeyRef.of(s, "nuclear_bridge.enabled"), ApplyTiming.RESTART)
                        .withNote("Read once at game start: a change applies after a restart."))
                .latch("create-nuclear-enlightend-radiation")
                .override(KeyOverride.at(s, "nuclear_bridge.carried_items.lowRadioactive")
                        .label("Carried dose: low items").timing(ApplyTiming.RESTART)
                        .note("Per carried item, 0 to 1000. Create Nuclear's raw uranium is 3."))
                .override(KeyOverride.at(s, "nuclear_bridge.carried_items.mediumRadioactive")
                        .label("Carried dose: medium items").timing(ApplyTiming.RESTART)
                        .note("Per carried item, 0 to 1000."))
                .override(KeyOverride.at(s, "nuclear_bridge.carried_items.highRadioactive")
                        .label("Carried dose: high items").timing(ApplyTiming.RESTART)
                        .note("Per carried item, 0 to 1000."))
                .override(KeyOverride.at(s, "nuclear_bridge.carried_items.extremeRadioactive")
                        .label("Carried dose: extreme items").timing(ApplyTiming.RESTART)
                        .note("Per carried item, 0 to 1000."))
                .override(KeyOverride.at(s, "nuclear_bridge.placedBlockDoseMultiplier")
                        .label("Placed block strength").timing(ApplyTiming.LIVE).step(0.1)
                        .note("0 to 100. At 1.0 an Irradium Block gives Radiation I within 8 blocks."))
                .override(KeyOverride.at(s, "nuclear_bridge.lineOfSightShielding")
                        .label("Blocks shield radiation").timing(ApplyTiming.LIVE))
                .override(KeyOverride.at(s, "nuclear_bridge.depletedIrradiumResistance")
                        .label("Depleted irradium resistance").timing(ApplyTiming.LIVE).step(0.05)
                        .note("0 to 1; 1.0 is immune."))
                .override(KeyOverride.at(s, "nuclear_bridge.thermalHazmatResistancePerPiece")
                        .label("Thermal hazmat resistance per piece").timing(ApplyTiming.LIVE).step(0.05)
                        .note("0 to 1. Create Nuclear's own suit gives 0.25 per piece."))
                .override(KeyOverride.at(s, "nuclear_bridge.enlightendResistanceEffect")
                        .label("Resistance effect strength per level").timing(ApplyTiming.RESTART).step(0.05)
                        .note("0 to 1; 0 leaves Enlightend's effect unchanged."))
                .override(KeyOverride.at(s, "nuclear_bridge.creativeImmune")
                        .label("Creative players are immune").timing(ApplyTiming.RESTART))
                .note("Needs both Create Nuclear and Enlightend. Create Nuclear's own enabled_item_radiation switch "
                        + "also turns irradium radiation off.")
                .note("Off gives each mod its own separate radiation back, after a restart.")
                .note("On a server the server's value decides; edit it from the server, not from a client copy.")
                .note("The Create Nuclear and Oh No, More Meteors weave has its own master switch, but its Enlightend-specific features also require this radiation merge to be enabled (restart required).")
                .lasting("Item radiation tables and the resistance effect stay registered until the game restarts",
                        false, ApplyTiming.RESTART)
                .lasting("Irradium names, reactor rod types, the enriching recipe and shared immunity tags stay while "
                        + "both mods are installed", true, null)
                .icon("minecraft:glowstone_dust")
                .build());
    }

    private static void shiba(CatalogSink sink) {
        String s = ForgeSpecStore.idFor(SHIBA_FILE);
        sink.store(ForgeSpecStore.of(SHIBA_FILE, () -> ShibaArmorConfig.SPEC));
        sink.bridge(BridgeDef.builder("quark-vanilla-backport-shiba-armor")
                .name("Quark and Vanilla Backport Shiba Armor")
                .summary("Lets Quark Shiba dogs wear wolf armor, with optional Mending XP for worn armor.")
                .group(BridgeGroup.CREATURES)
                .requires("quark", "vanillabackport")
                .optional("overdueoverhauls")
                .scope(s)
                .master(MasterSpec.single(KeyRef.of(s, "shiba_armor.enable"), ApplyTiming.LIVE))
                .override(KeyOverride.at(s, "shiba_armor.mendingSearchRadius")
                        .label("Mending XP search radius").timing(ApplyTiming.LIVE).step(1.0)
                        .note("Blocks, 1 to 128. Ignored when Overdue Overhauls is installed; use its own "
                                + "wolf_armor.mendingSearchRadius instead."))
                .note("Take armor off your Shibas before switching this off: while off, worn armor cannot be removed "
                        + "and gives no protection or Mending XP.")
                .icon("minecraft:iron_chestplate")
                .build());
    }
}
