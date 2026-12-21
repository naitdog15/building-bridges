package com.temog.notminelegacy.buildingbridges.configui.catalog;

import java.util.List;
import java.util.Map;

import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesRemapConfig;
import com.temog.notminelegacy.buildingbridges.compat.trims.TrimBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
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

/**
 * Catalog batch 03: Corpse Vultures (spec store), Dunes Cross-Mod Compat and Armor Trims (properties stores).
 *
 * <p>Only static members are compile-time constants; the constructor is empty. Config classes are referenced
 * only inside method bodies and lambdas, and never any gate, goal or handler class.
 */
public final class CatalogPart03 implements BridgeCatalogPart {

    private static final String VULTURE_FILE = "buildingbridges/alex-mobs-&-naturalist-vultures.toml";
    private static final String DUNES_FILE = "buildingbridges-dunes-compat.properties";
    private static final String TRIMS_FILE = "buildingbridges-armor-trims.properties";

    private static final String RESOURCE_ID = "[a-z0-9_.-]+:[a-z0-9_./-]+";
    private static final String TAG_OR_ID = "#?" + RESOURCE_ID;

    public CatalogPart03() {}

    @Override
    public void contribute(CatalogSink sink) {
        vultures(sink);
        dunes(sink);
        trims(sink);
    }

    // ---------------------------------------------------------------- vultures

    private static void vultures(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(VULTURE_FILE);
        sink.store(ForgeSpecStore.of(VULTURE_FILE, () -> VultureConfig.SPEC));

        KeyRef clearArea = KeyRef.of(store, "vulture.flush.clearAreaRadius");
        KeyRef natFlush = KeyRef.of(store, "vulture.flush.natFlushRadius");
        KeyRef soulFlush = KeyRef.of(store, "vulture.flush.soulFlushRadius");
        KeyRef detect = KeyRef.of(store, "vulture.circling.corpseDetectRange");
        KeyRef radius = KeyRef.of(store, "vulture.circling.circleRadius");
        KeyRef altitude = KeyRef.of(store, "vulture.circling.circleAltitude");
        KeyRef callMin = KeyRef.of(store, "vulture.landedCall.landedCallIntervalMinTicks");
        KeyRef callMax = KeyRef.of(store, "vulture.landedCall.landedCallIntervalMaxTicks");
        KeyRef inner = KeyRef.of(store, "vulture.disturbance.disturbanceInnerBandFraction");
        KeyRef edge = KeyRef.of(store, "vulture.disturbance.disturbanceEdgeBandFraction");

        sink.bridge(BridgeDef.builder("alex-mobs-naturalist-vultures")
                .name("Corpse Vultures")
                .summary("Vultures circle a dying player, land on corpses, feed, and take off again when "
                        + "someone walks too close. Works for Alex's Mobs soul vultures and Naturalist vultures.")
                .group(BridgeGroup.CREATURES)
                .requires("whatremains")
                .optional("alexsmobs", "naturalist")
                .scope(store, "vulture")
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:feather")
                .note("The master switch stops every vulture goal from this bridge (circling, landing, feeding, "
                        + "flushing, beak-food eating). Your other settings are kept.")
                .note("Feeding has its own switch below, which stops only the feeding attempt; vultures still "
                        + "circle and land. The corpse side has a separate switch in the What Remains config.")
                .note("Eating from a player's stored inventory also needs the mobGriefing gamerule.")
                .override(KeyOverride.at(store, "vulture.feeding.enableCorpseFeeding")
                        .note("Only stops the feeding attempt. Turn off the bridge master to stop the whole behaviour."))
                .override(KeyOverride.at(store, "vulture.soulVulture.soulVultureNetherOnly")
                        .note("When on, soul vultures only run this bridge's corpse behaviour in the Nether."))
                .override(KeyOverride.at(store, "vulture.circling.corpseDetectRange")
                        .note("Must reach the orbit (about 1.25 x the orbit distance); a smaller value is raised "
                                + "automatically when used."))
                .override(KeyOverride.at(store, "vulture.flush.clearAreaRadius")
                        .note("Must be larger than both flush radii; a smaller value is raised automatically "
                                + "when used."))
                .rule(CrossFieldRule.warn(
                        "Clear area radius should be larger than both flush radii; the game will raise it for you.",
                        m -> num(m, clearArea) > Math.max(num(m, natFlush), num(m, soulFlush)),
                        clearArea, natFlush, soulFlush))
                .rule(CrossFieldRule.warn(
                        "Corpse detect range should reach the circling orbit (about 1.25 x sqrt(radius^2 + altitude^2)); "
                                + "the game will raise it for you.",
                        m -> num(m, detect) >= Math.sqrt(num(m, radius) * num(m, radius)
                                + num(m, altitude) * num(m, altitude)) * 1.25D,
                        detect, radius, altitude))
                .rule(CrossFieldRule.warn(
                        "Landed call maximum interval should be at least the minimum; the game will raise it for you.",
                        m -> num(m, callMax) >= num(m, callMin),
                        callMin, callMax))
                .rule(CrossFieldRule.warn(
                        "Disturbance edge band should be at least the inner band; the game will raise it for you.",
                        m -> num(m, edge) >= num(m, inner),
                        inner, edge))
                .build());
    }

    /** Numeric value of a prospective key. The framework skips a rule whose key is unknown; a non-number fails it. */
    private static double num(Map<KeyRef, Object> m, KeyRef k) {
        Object v = m.get(k);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        throw new IllegalStateException("not numeric: " + k.display());
    }

    // ---------------------------------------------------------------- dunes

    private static void dunes(CatalogSink sink) {
        FileStoreSchema schema = FileStoreSchema.builder()
                .bool("enabled", true, "Master switch for the whole Dunes cross-mod compat bridge.")
                .bool("dnl.enabled", true, "Dungeons Now Loading x The Dunes data and look packs.")
                .bool("coy.enabled", true, "Call of Yucatan x The Dunes data and look packs.")
                .bool("ntrials.enabled", true, "New Trails x The Dunes data pack.")
                .bool("vb.enabled", true, "Vanilla Backport x The Dunes pack; also stops Vanilla Backport's overworld Sulfur Caves.")
                .bool("spawns.enabled", true, "Dunes spawn fallback packs.")
                .bool("spawner_remap.enabled", true, "Rewrite spawners inside Dunes structures for the Dunes mobs.")
                .list("parched.candidates",
                        List.of("reinandruin:parched", "mountsofmayhem:parched", "minecraft:parched"),
                        "Entity ids tried, in order, for the parched mob used by spawner remapping.",
                        e -> e.matches(RESOURCE_ID))
                .intRange("sulfur_cube.weight", 8, 0, 10,
                        "Percent share of Sulfur Cubes added to mixed spawner pools that contain slime. "
                                + "0 turns it off; 1-4 are raised to 5.")
                .list("sulfur_cube.biomes", List.of(),
                        "Biome ids or #biome_tags where Sulfur Cubes may replace slime. Empty means everywhere.",
                        e -> e.matches(TAG_OR_ID))
                .string("mummy.id", "thedunes:mummy",
                        "Entity id of the mummy used by spawner remapping.",
                        s -> s.matches(RESOURCE_ID))
                .doubleRange("mummy.share", 0.5, 0.0, 1.0,
                        "Chance that an eligible spawner mapping is replaced by a mummy.")
                .timing("enabled", ApplyTiming.RESTART)
                .onSaved(DunesCompatConfig::invalidate)
                .onSaved(DunesRemapConfig::invalidate)
                .build();
        String store = "props:" + DUNES_FILE;
        sink.store(PropertiesFileStore.of(DUNES_FILE, schema));

        sink.bridge(BridgeDef.builder("dunes-compat")
                .name("Dunes Cross-Mod Compat")
                .summary("Optional data packs that join The Dunes to Dungeons Now Loading, Call of Yucatan, "
                        + "New Trails and Vanilla Backport. Each module can be switched on its own.")
                .group(BridgeGroup.DATA_PACKS)
                .requires("thedunes")
                .optional("dungeonnowloading", "call_of_yucutan", "ntrials", "vanillabackport")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .latch("dunes-compat")
                .icon("minecraft:sandstone")
                .note("Packs are mounted while the game starts, so every change here needs a full game restart.")
                .note("Switching the bridge off keeps your module and remap settings for when you switch it back on.")
                .note("This file belongs to the machine that runs the game or server; look packs are read by each "
                        + "player's own game.")
                .lasting("Structures already generated keep their remapped spawners", true, null)
                .override(KeyOverride.at(store, "dnl.enabled").label("Dungeons Now Loading pack"))
                .override(KeyOverride.at(store, "coy.enabled").label("Call of Yucatan pack"))
                .override(KeyOverride.at(store, "ntrials.enabled").label("New Trails pack"))
                .override(KeyOverride.at(store, "vb.enabled").label("Vanilla Backport pack")
                        .note("Also hides Vanilla Backport's overworld Sulfur Caves; affects new chunks only."))
                .override(KeyOverride.at(store, "spawns.enabled").label("Dunes spawn packs"))
                .override(KeyOverride.at(store, "spawner_remap.enabled").label("Spawner remapping")
                        .note("Applies to structures placed after the next restart."))
                .override(KeyOverride.at(store, "parched.candidates").label("Parched mob candidates"))
                .override(KeyOverride.at(store, "sulfur_cube.weight").label("Sulfur Cube share (%)"))
                .override(KeyOverride.at(store, "sulfur_cube.biomes").label("Sulfur Cube biomes"))
                .override(KeyOverride.at(store, "mummy.id").label("Mummy entity id"))
                .override(KeyOverride.at(store, "mummy.share").label("Mummy share"))
                .build());
    }

    // ---------------------------------------------------------------- armor trims

    private static void trims(CatalogSink sink) {
        FileStoreSchema schema = FileStoreSchema.builder()
                .bool("enabled", true, "Master switch for the whole armor trims bridge.")
                .bool("palette_merge.enabled", true, "Merge trim colour palettes so modded armor can show trims.")
                .bool("pattern_icons.enabled", true, "Per-pattern trim icons for the trim icon reader.")
                .bool("deep_aether_lang.enabled", true, "Deep Aether stormforged trim material name.")
                .bool("nf_template_tag.enabled", true, "Nekoma's Fixed jewel smithing template tag.")
                .bool("ru_prismarite.enabled", true, "Remove Regions Unexplored prismarite cluster from trim materials.")
                .bool("audit_log.enabled", true, "Log a palette audit line each time the trim atlas loads.")
                .bool("deep_aether_darker.enabled", true, "Darker trim palettes for Deep Aether armor.")
                .bool("glove_icons.enabled", true, "Draw trims on Aether glove icons from the material sprite.")
                .bool("aether_trimmable.enabled", true, "Make Aether valkyrie armor and gloves trimmable.")
                .timing("enabled", ApplyTiming.RESTART)
                .timing("palette_merge.enabled", ApplyTiming.RESOURCE_RELOAD)
                .timing("audit_log.enabled", ApplyTiming.RESOURCE_RELOAD)
                .timing("glove_icons.enabled", ApplyTiming.RESOURCE_RELOAD)
                .onSaved(TrimBridgeConfig::invalidate)
                .build();
        String store = "props:" + TRIMS_FILE;
        sink.store(PropertiesFileStore.of(TRIMS_FILE, schema));

        sink.bridge(BridgeDef.builder("armor-trims")
                .name("Armor Trims Bridge")
                .summary("Makes armor trims work across modded armor, materials and patterns, with matching "
                        + "icons and names, including Deep Aether and Aether armor.")
                .group(BridgeGroup.ITEMS)
                .optional("overdueoverhauls", "notminelegacy", "deep_aether", "nekomasfixed",
                        "regions_unexplored", "aether")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .latch("armor-trims")
                .icon("minecraft:netherite_upgrade_smithing_template")
                .note("Most parts mount packs while the game starts, so a full game restart applies every change. "
                        + "The palette, glove icon and audit log options also re-read on a resource reload (F3+T) "
                        + "once saved.")
                .note("Switching the bridge off keeps the individual options for when you switch it back on.")
                .note("Icon, name and palette options are read by each player's own game; the trimmable-armor "
                        + "and template options are read by the world host.")
                .override(KeyOverride.at(store, "palette_merge.enabled").label("Palette merge"))
                .override(KeyOverride.at(store, "pattern_icons.enabled").label("Pattern icons"))
                .override(KeyOverride.at(store, "deep_aether_lang.enabled").label("Deep Aether names"))
                .override(KeyOverride.at(store, "nf_template_tag.enabled").label("Nekoma's Fixed template tag"))
                .override(KeyOverride.at(store, "ru_prismarite.enabled").label("Regions Unexplored prismarite fix"))
                .override(KeyOverride.at(store, "audit_log.enabled").label("Palette audit log")
                        .note("Only writes a log line; changes no gameplay."))
                .override(KeyOverride.at(store, "deep_aether_darker.enabled").label("Deep Aether darker palettes"))
                .override(KeyOverride.at(store, "glove_icons.enabled").label("Aether glove icons"))
                .override(KeyOverride.at(store, "aether_trimmable.enabled").label("Aether trimmable armor"))
                .build());
    }
}
