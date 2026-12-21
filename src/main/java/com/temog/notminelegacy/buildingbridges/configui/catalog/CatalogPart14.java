package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.CollisionRegistryToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.EcosystemEngineToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.LsoTemperatureModifiersToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 14: LSO temperature modifiers, the mob collision registry and the ecosystem spec engine.
 * None of the three had a config class, so each gets a master-only toggle spec (config.toggle package).
 * The per-mob JSON data of the collision and ecosystem engines is deliberately not exposed as settings.
 */
public final class CatalogPart14 implements BridgeCatalogPart {

    public CatalogPart14() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, LsoTemperatureModifiersToggle.SPEC, LsoTemperatureModifiersToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, CollisionRegistryToggle.SPEC, CollisionRegistryToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, EcosystemEngineToggle.SPEC, EcosystemEngineToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        String lso = ForgeSpecStore.idFor(LsoTemperatureModifiersToggle.FILE);
        sink.store(ForgeSpecStore.of(LsoTemperatureModifiersToggle.FILE, () -> LsoTemperatureModifiersToggle.SPEC));
        sink.bridge(BridgeDef.builder("lso-temperature-modifiers")
                .name("LSO: Dunes Heatwave and Irradium Furnace Heat")
                .summary("Adds extra body heat in Legendary Survival Overhaul during a Dunes heatwave and next to a "
                        + "burning Irradium Furnace. Turning it off removes both heat sources.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivaloverhaul")
                .optional("thedunes", "enlightened_end")
                .master(MasterSpec.single(KeyRef.of(lso, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect on the next temperature tick."))
                .timing(ApplyTiming.LIVE)
                .note("Heatwave needs The Dunes and the furnace needs Enlightend; each part only acts when its mod is installed.")
                .note("The heat amounts (8 degrees for the heatwave, 6 for the furnace within 8 blocks) are fixed in code and cannot be changed here.")
                .note("Off stops the heat but the modifiers stay registered with Legendary Survival Overhaul; they simply add nothing.")
                .icon("minecraft:magma_block")
                .build());

        String col = ForgeSpecStore.idFor(CollisionRegistryToggle.FILE);
        sink.store(ForgeSpecStore.of(CollisionRegistryToggle.FILE, () -> CollisionRegistryToggle.SPEC));
        sink.bridge(BridgeDef.builder("collision-registry")
                .name("Mob Collision Registry")
                .summary("Resolves clashes between mobs that several mods add (such as deer, elephants or snails): "
                        + "shared drops, sounds, spawns and advancements. Turning it off lets each mod's own mob behave natively.")
                .group(BridgeGroup.FRAMEWORKS)
                .optional("alexsmobs", "naturalist", "crittersandcompanions")
                .master(MasterSpec.single(KeyRef.of(col, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect immediately for new events."))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("The individual mob rules are data pack files (data/buildingbridges/collision) and are not editable here.")
                .note("Turn off mid-session with care: if a mod's mob was being replaced by another mod's, both may appear.")
                .lasting("Mobs already replaced, advancements already granted and drops already forwarded stay as they are", true, null)
                .icon("minecraft:piston")
                .build());

        String eco = ForgeSpecStore.idFor(EcosystemEngineToggle.FILE);
        sink.store(ForgeSpecStore.of(EcosystemEngineToggle.FILE, () -> EcosystemEngineToggle.SPEC));
        sink.bridge(BridgeDef.builder("ecosystem-engine")
                .name("Ecosystem Spec Engine")
                .summary("Data-driven mob behaviour for Alex's Mobs, Naturalist, Critters and Companions and vanilla animals: "
                        + "predation, fear, defense, scavenging, foraging and sleep. Turning it off returns mobs to their native AI.")
                .group(BridgeGroup.FRAMEWORKS)
                .optional("alexsmobs", "naturalist", "crittersandcompanions")
                .master(MasterSpec.single(KeyRef.of(eco, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect immediately for new decisions; fear-flee goals stop on their next tick, other attached goals may finish their current action."))
                .timing(ApplyTiming.LIVE)
                .note("Covers about 150 per-mob rule files (data/buildingbridges/ecosystem); they are not editable here.")
                .note("Sleep cycles that rely on these rules also stop; resting mobs wake up.")
                .note("Other Building Bridges bridges (bears, cockroaches, vultures, sleep options) keep their own switches.")
                .icon("minecraft:bone")
                .build());
    }
}
