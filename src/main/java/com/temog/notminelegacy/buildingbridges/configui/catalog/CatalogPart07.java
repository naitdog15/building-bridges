package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.temog.notminelegacy.buildingbridges.config.EnlightendOreDropsConfig;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Catalog part 07: Alex's Mobs and Naturalist cockroaches, Enlightend ore experience and the
 * Legendary Survival Overhaul bridge. Only compile-time constants are static; BB config classes are
 * touched only inside {@link #contribute}.
 */
public final class CatalogPart07 implements BridgeCatalogPart {

    public CatalogPart07() {}

    @Override
    public void contribute(CatalogSink sink) {
        cockroaches(sink);
        enlightendOre(sink);
        legendarySurvival(sink);
    }

    // ------------------------------------------------------------------------------------------
    // Cockroaches
    // ------------------------------------------------------------------------------------------

    private static void cockroaches(CatalogSink sink) {
        final String file = "buildingbridges/alex-mobs-&-naturalist-cockroaches.toml";
        String store = ForgeSpecStore.idFor(file);
        sink.store(ForgeSpecStore.of(file, () -> CockroachConfig.SPEC));
        final String sectionNote = "Section switch. The other settings in this section only matter while it is on.";
        sink.bridge(BridgeDef.builder("alex-mobs-naturalist-cockroaches")
                .name("Alex's Mobs and Naturalist Cockroaches")
                .summary("Cockroaches camp in containers and lay oothecae, hide in beds, avoid threats, dodge cats, "
                        + "and can fly or climb walls.")
                .group(BridgeGroup.CREATURES)
                .requires("alexsmobs")
                .optional("naturalist")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.NEXT_SPAWN))
                .timing(ApplyTiming.NEXT_SPAWN)
                // Section switches are shown as normal settings inside this screen, not as the bridge master.
                .override(KeyOverride.at(store, "cockroaches.beds.bedHidingEnabled")
                        .label("Bed hiding").note(sectionNote))
                .override(KeyOverride.at(store, "cockroaches.threats.threatAvoidanceEnabled")
                        .label("Threat avoidance").timing(ApplyTiming.NEXT_SPAWN)
                        .note(sectionNote)
                        .note("Avoidance goals are added when a cockroach is created, so this applies to "
                                + "cockroaches created or loaded after the change."))
                .override(KeyOverride.at(store, "cockroaches.catHunt.catHuntEnabled")
                        .label("Cat hunting").note(sectionNote))
                .override(KeyOverride.at(store, "cockroaches.flight.flightEnabled")
                        .label("Flight").note(sectionNote))
                .override(KeyOverride.at(store, "cockroaches.climb.climbEnabled")
                        .label("Wall climbing").note(sectionNote))
                // Distances are read once when a cockroach is created.
                .override(KeyOverride.at(store, "cockroaches.threats.ironGolemAvoidDistance")
                        .timing(ApplyTiming.NEXT_SPAWN).step(1).note("Applies to cockroaches created or loaded after the change."))
                .override(KeyOverride.at(store, "cockroaches.threats.villagerAvoidDistance")
                        .timing(ApplyTiming.NEXT_SPAWN).step(1).note("Applies to cockroaches created or loaded after the change."))
                .override(KeyOverride.at(store, "cockroaches.threats.catAvoidDistance")
                        .timing(ApplyTiming.NEXT_SPAWN).step(1).note("Applies to cockroaches created or loaded after the change."))
                .override(KeyOverride.at(store, "cockroaches.threats.huntingCatAvoidDistance")
                        .timing(ApplyTiming.NEXT_SPAWN).step(1).note("Applies to cockroaches created or loaded after the change."))
                // Silent clamps in CockroachConfig: tell the player what actually happens.
                .override(KeyOverride.at(store, "cockroaches.containerFoodTicks")
                        .note("Capped by the bridge: any value above 200 ticks (10 seconds) behaves as 200."))
                .override(KeyOverride.at(store, "cockroaches.containerOothecaChance").step(0.05)
                        .note("Floored by the bridge: any value below 0.9 behaves as 0.9."))
                .override(KeyOverride.at(store, "cockroaches.containerOpenEjectChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.containerHatchResumePopulation")
                        .note("Keep this at or below the container population limit."))
                .override(KeyOverride.at(store, "cockroaches.containerFoodItems")
                        .note("Item ids such as minecraft:bread, added to the edible items and the "
                                + "#buildingbridges:cockroach_container_foods tag. An empty list adds nothing."))
                .override(KeyOverride.at(store, "cockroaches.altLocomotion.altWanderMaxLoadedRoaches")
                        .label("Flight and climb population cap")
                        .note("Performance guard. Flying and climbing do not start while more cockroaches than this "
                                + "are loaded in the level; 0 stops them whenever any cockroach is loaded."))
                .override(KeyOverride.at(store, "cockroaches.altLocomotion.altLocomotionSpeedScale").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.beds.bedEntryChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.beds.bedInHideChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.beds.bedUnderSleepEjectChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.beds.bedInSleepEjectChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.catHunt.catHuntEscapeChance").step(0.05))
                .override(KeyOverride.at(store, "cockroaches.flight.flightChance").step(0.01))
                .override(KeyOverride.at(store, "cockroaches.climb.climbChance").step(0.01))
                // Soft min/max pairs: the game swaps or clamps them, but the screen should not let a bad pair through.
                .rule(pair(store, "cockroaches.beds.bedHideMinTicks", "cockroaches.beds.bedHideMaxTicks",
                        "Minimum bed hide time cannot be longer than the maximum."))
                .rule(pair(store, "cockroaches.catHunt.catPlayHoldMinTicks", "cockroaches.catHunt.catPlayHoldMaxTicks",
                        "Minimum cat hold time cannot be longer than the maximum."))
                .rule(pair(store, "cockroaches.catHunt.catPlayReleaseMinTicks", "cockroaches.catHunt.catPlayReleaseMaxTicks",
                        "Minimum cat watch time cannot be longer than the maximum."))
                .rule(pair(store, "cockroaches.flight.flightMinDistance", "cockroaches.flight.flightMaxDistance",
                        "Minimum flight distance cannot be longer than the maximum."))
                .rule(pair(store, "cockroaches.climb.climbMinHeight", "cockroaches.climb.climbMaxHeight",
                        "Minimum climb height cannot be taller than the maximum."))
                .rule(pair(store, "cockroaches.climb.climbPerchMinTicks", "cockroaches.climb.climbPerchMaxTicks",
                        "Minimum perch time cannot be longer than the maximum."))
                .note("Turning this off hands cockroaches back to Alex's Mobs: no container camping, bed hiding, "
                        + "threat avoidance, cat hunts, flying or wall climbing, and Alex's Mobs drops its own egg again.")
                .note("Goals are added when a cockroach is created. Cockroaches already loaded keep the goals "
                        + "installed for them until they unload, but stop using them while this is off.")
                .note("Cockroaches that are camping in containers or hiding in burrows are released when this is turned off.")
                .note("Some of the bridge's effects belong to the predator side (spiders, lizards and snakes hunting "
                        + "cockroaches) and are covered by the predation bridge, not this switch.")
                .lasting("Cockroaches keep their small crawl hitbox and gap-passing navigation", true, null)
                .lasting("Placed oothecae still hatch, and cockroaches stored in containers or beds still come out", true, null)
                .lasting("Cockroaches loaded before the switch was turned off do not get Alex's Mobs' own light-fleeing goal back",
                        false, ApplyTiming.NEXT_SPAWN)
                .icon("minecraft:spider_eye")
                .build());
    }

    private static CrossFieldRule pair(String store, String minPath, String maxPath, String english) {
        KeyRef min = KeyRef.of(store, minPath);
        KeyRef max = KeyRef.of(store, maxPath);
        return CrossFieldRule.block(english,
                values -> ((Number) values.get(min)).doubleValue() <= ((Number) values.get(max)).doubleValue(),
                min, max);
    }

    // ------------------------------------------------------------------------------------------
    // Enlightend ore experience
    // ------------------------------------------------------------------------------------------

    private static void enlightendOre(CatalogSink sink) {
        final String file = "buildingbridges/enlightend-ore-drops.toml";
        String store = ForgeSpecStore.idFor(file);
        sink.store(ForgeSpecStore.of(file, () -> EnlightendOreDropsConfig.SPEC));
        sink.bridge(BridgeDef.builder("enlightend-ore-drops")
                .name("Enlightend Ore Experience")
                .summary("Malachite Ore and Adamantite Node give mining experience, like vanilla coal ore and nether gold ore.")
                .group(BridgeGroup.ITEMS)
                .requires("enlightened_end")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "ore_drops.oreExperience"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .override(KeyOverride.at(store, "ore_drops.oreExperience")
                        .label("Experience from Malachite Ore and Adamantite Node")
                        .note("Silk Touch, the wrong tool and creative mode give nothing, like vanilla ores. Drops are unchanged."))
                .note("Off leaves Enlightend exactly as it ships: these blocks give no experience.")
                .icon("minecraft:coal_ore")
                .build());
    }

    // ------------------------------------------------------------------------------------------
    // Legendary Survival Overhaul bridge
    // ------------------------------------------------------------------------------------------

    private static void legendarySurvival(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(LsoBridgeConfig.FILE);
        sink.store(ForgeSpecStore.of(LsoBridgeConfig.FILE, () -> LsoBridgeConfig.SPEC));
        sink.bridge(BridgeDef.builder("legendary-survival-overhaul-advisories")
                .name("Legendary Survival Overhaul Bridge")
                .summary("Startup advisories, a Serene Seasons coverage audit, a shader blur guard, gamerule control "
                        + "and repairs to Legendary Survival Overhaul's own config.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivaloverhaul")
                .optional("sereneseasons")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .latch("legendary-survival-overhaul-advisories")
                // The low-hydration blur gate runs on the client, so the master and that one key are mirrored.
                .mirrorToClients()
                .mirror(KeyRef.of(store, "client.lowHydrationBlurWithShaders"))
                .override(KeyOverride.at(store, "advisories.enabled")
                        .label("Startup advisories").timing(ApplyTiming.RESTART)
                        .note("Log messages only. Silences the warnings about Tough As Nails, First Aid and Sinytra Connector; behaviour never changes."))
                .override(KeyOverride.at(store, "sereneseasons.coverageAudit")
                        .label("Serene Seasons coverage audit").timing(ApplyTiming.DATAPACK_RELOAD)
                        .note("Log messages only. Runs at server start and on /reload, not when this value changes."))
                .override(KeyOverride.at(store, "client.lowHydrationBlurWithShaders")
                        .label("Allow low-hydration blur under shaders").timing(ApplyTiming.RESTART)
                        .note("Off suppresses the blur while an Oculus or Iris shader pack is active, because it can break the shader. "
                                + "On lets LSO's blur run. The value used is the one from the server you are playing on."))
                .override(KeyOverride.at(store, "gamerules.manageNaturalRegenerationGamerule")
                        .label("LSO writes the natural regeneration gamerule").timing(ApplyTiming.WORLD_RELOAD)
                        .note("On is LSO's stock behaviour: it overwrites the gamerule on every world load. "
                                + "Off stops that, so /gamerule and the world value stand. Existing worlds keep their current value."))
                .override(KeyOverride.at(store, "lsoconfig.fixInWaterDistanceKey")
                        .label("Repair the in-water distance key").timing(ApplyTiming.RESTART)
                        .note("Changes gameplay: underwater heat and cold reach halves from 0.5 to 0.25. "
                                + "Forge rewrites LSO's config once to add the new key."))
                .override(KeyOverride.at(store, "lsoconfig.overridePerformanceDefaults")
                        .label("Cheaper LSO performance defaults").timing(ApplyTiming.RESTART)
                        .note("Only changes the defaults of newly generated LSO configs. An LSO config that already exists keeps its values."))
                .override(KeyOverride.at(store, "lsoconfig.fixInvalidListDefaults")
                        .label("Remove absent-mod ids from LSO list defaults").timing(ApplyTiming.RESTART)
                        .note("Prevents a config rewrite loop when the optional mods in LSO's default lists are not installed."))
                .override(KeyOverride.at(store, "lsoconfig.relaxIdentifierValidators")
                        .label("Accept ids of absent mods in LSO lists").timing(ApplyTiming.RESTART)
                        .note("Loosens LSO's entity and effect id checks to syntax only, so ids for mods that are not installed are kept."))
                .note("Master off: the four LSO config repairs, the gamerule opt-out and the blur guard all stop, the "
                        + "advisories and audit stay quiet, and LSO runs as it ships. The repairs are read at launch, so "
                        + "the master needs a restart.")
                .note("The gamerule and config repairs only apply to Legendary Survival Overhaul 2.4.6. On any other version they do nothing.")
                .note("Every setting here is restart-only except the audit (next server start or /reload) and the gamerule (next world load).")
                .lasting("LSO's own config file keeps any key the repairs already added after Forge rewrote it", true, null)
                .icon("minecraft:water_bucket")
                .build());
    }
}
