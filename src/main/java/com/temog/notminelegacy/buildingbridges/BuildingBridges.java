package com.temog.notminelegacy.buildingbridges;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.collision.CollisionLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
// The universal spawn framework imports nothing from any bridged mod — every cross-mod handle is a
// ResourceLocation string inside a spec JSON (Deeper and Darker in particular is reached ONLY that
// way and is deliberately not a compile dependency), so these four are safe to import
// unconditionally, same reasoning as the LsoIntegration note below.
import com.temog.notminelegacy.buildingbridges.spawn.BuildingBridgesSpawnBiomeModifier;
import com.temog.notminelegacy.buildingbridges.spawn.SpawnConfigGates;
import com.temog.notminelegacy.buildingbridges.spawn.SpawnDiagnostics;
import com.temog.notminelegacy.buildingbridges.spawn.SpawnGuardEvents;
import com.temog.notminelegacy.buildingbridges.spawn.SpawnLoader;
import com.temog.notminelegacy.buildingbridges.events.CollisionBridgeHandler;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSpiderEventHandler;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBedEventHandler;
import com.temog.notminelegacy.buildingbridges.events.AMRhinocerosChargeEvents;
import com.temog.notminelegacy.buildingbridges.events.AMRhinocerosCalfHurtEvents;
import com.temog.notminelegacy.buildingbridges.events.AMRhinocerosTargetGuardEvents;
import com.temog.notminelegacy.buildingbridges.events.AMElephantCalfHurtEvents;
import com.temog.notminelegacy.buildingbridges.events.AlexsMobsFrogPredationEvents;
import com.temog.notminelegacy.buildingbridges.events.WhatRemainsFlyCorpseEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistVultureCorpseEvents;
import com.temog.notminelegacy.buildingbridges.events.AMSoulVultureCorpseEvents;
import com.temog.notminelegacy.buildingbridges.events.WhatRemainsCrowCorpseEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistBearCubDeathEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistBearHurtEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistBearGrizzlyOverrideHandler;
import com.temog.notminelegacy.buildingbridges.command.BuildingBridgesCommands;
import com.temog.notminelegacy.buildingbridges.events.NaturalistBearMountedAttackEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistBearStandoffEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistPredationEvents;
import com.temog.notminelegacy.buildingbridges.events.NaturalistEcosystemBehaviorEvents;
import com.temog.notminelegacy.buildingbridges.events.AMEcosystemBehaviorEvents;
import com.temog.notminelegacy.buildingbridges.events.VanillaEcosystemBehaviorEvents;
import com.temog.notminelegacy.buildingbridges.events.EcosystemDefenseEvents;
import com.temog.notminelegacy.buildingbridges.compat.chestvariants.ChestVariantBridge;
// ReachMergeGate imports nothing from any bridged mod, so it is safe to load unconditionally;
// ReachMergeBridge imports Aether directly and is only ever touched behind ReachMergeGate#isOpen.
import com.temog.notminelegacy.buildingbridges.compat.deepaether.ReachMergeBridge;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsSkyStoneLook;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRitesBridge;
import com.temog.notminelegacy.buildingbridges.compat.meteors.rites.MeteorRitesGate;
import com.temog.notminelegacy.buildingbridges.compat.meteors.ward.MeteorWardBridge;
import com.temog.notminelegacy.buildingbridges.compat.meteors.ward.MeteorWardGate;
import com.temog.notminelegacy.buildingbridges.compat.deepaether.ReachMergeGate;
import com.temog.notminelegacy.buildingbridges.compat.lso.LsoBridge;
// Importing LsoIntegration here is safe even when LSO is absent: an import alone never
// classloads a class, only executing code that references it does. Every reference to
// LsoIntegration below sits behind a ModList.isLoaded("legendarysurvivaloverhaul") gate at the
// call site, so the class is only ever classloaded when LSO is actually present.
import com.temog.notminelegacy.buildingbridges.compat.lso.LsoIntegration;
// The four nekomasfixed compat classes below import nothing from nekomasfixed, ntrials or
// vanillabackport — every cross-mod handle they touch is resolved by ResourceLocation through
// ForgeRegistries (or, for the break handler, off a plain vanilla Container) at the point of use —
// so importing them here is safe with every companion absent, same reasoning as the LsoIntegration
// note above. (NekomasHollowLogSupport is deliberately NOT imported here: only the mixins reach it,
// from behind the plugin's gate.)
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasBackportAudit;
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasHollowLogContentsDrop;
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasNautilusShellPets;
import com.temog.notminelegacy.buildingbridges.compat.notminelegacy.CapybaraScaleBridge;
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasTrialRewardLoot;
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasWildfireDropLoot;
// NekomasHollowLogUnify is the exception to the note above: it references Quark and Zeta types
// directly. Importing it here is still safe — an import alone only records a name, and the class
// resolves on first use, which is behind the nekomasfixed + quark gate in onCommonSetup — exactly
// the LsoIntegration arrangement.
import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasHollowLogUnify;
import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkPickarangSoundBridge;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkPickarangWhooshEvents;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkPickarangChargeEvents;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkPickarangFlightEvents;
import com.temog.notminelegacy.buildingbridges.client.QuarkPickarangInputHandler;
import com.temog.notminelegacy.buildingbridges.client.QuarkPickarangChargeOverlay;
import com.temog.notminelegacy.buildingbridges.compat.taxtg.TaxTreeNaturalizer;
import com.temog.notminelegacy.buildingbridges.events.VariantChestEvents;
import com.temog.notminelegacy.buildingbridges.events.EntityEffectVisualSyncTracker;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.CrowConfig;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.NekomasBackportConfig;
import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;
import com.temog.notminelegacy.buildingbridges.config.NekomasShellPetsConfig;
import com.temog.notminelegacy.buildingbridges.config.NmlScaleConfig;
import com.temog.notminelegacy.buildingbridges.config.NekomasTrialsConfig;
import com.temog.notminelegacy.buildingbridges.config.ReachMergeConfig;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import com.temog.notminelegacy.buildingbridges.config.SkreecherBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.SleepAnimationClientConfig;
import com.temog.notminelegacy.buildingbridges.config.SpawnFrameworkConfig;
import com.temog.notminelegacy.buildingbridges.config.TaxTreeGiantCompatConfig;
import com.temog.notminelegacy.buildingbridges.config.VultureConfig;
import com.temog.notminelegacy.buildingbridges.crafting.MobJarIngredient;
import com.temog.notminelegacy.buildingbridges.crafting.SilverfishJarIngredient;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesFeatures;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesPOI;
import com.temog.notminelegacy.compat.AnimalVariantBridge;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDevourHoneyGoal;
import net.minecraft.world.item.Item;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Path;

import java.util.HashSet;
import java.util.Set;

import org.slf4j.Logger;

/**
 * Bridge module for cross-mod integrations that do not belong to a single
 * content jar.
 */
@Mod(BuildingBridges.MODID)
public class BuildingBridges {

    public static final String MODID = "buildingbridges";
    private static final Logger LOGGER = LogUtils.getLogger();

    // Biome-modifier serializer registry for the universal spawn framework. Unlike the five
    // DeferredRegisters above (blocks, features, POIs, particles, variant sounds) this one holds a
    // single unit codec and has no registry class of its own, so it lives here beside the entry
    // point that subscribes it.
    private static final DeferredRegister<Codec<? extends BiomeModifier>> BB_BIOME_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, MODID);

    @SuppressWarnings("removal")
    public BuildingBridges() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        VariantSoundRegistry.register(modEventBus);
        BuildingBridgesBlocks.register(modEventBus);
        BuildingBridgesFeatures.register(modEventBus);
        BuildingBridgesPOI.register(modEventBus);
        BuildingBridgesParticles.register(modEventBus);
        // Spawn-framework biome-modifier codec. bootstrap() only fills the DeferredRegister; the
        // register() call below is what subscribes it to the mod bus, so both must happen here in
        // the constructor like every other DeferredRegister in this module.
        BuildingBridgesSpawnBiomeModifier.bootstrap(BB_BIOME_MODIFIERS);
        BB_BIOME_MODIFIERS.register(modEventBus);
        BuildingBridgesNetwork.register();
        AnimalVariantBridge.register(VariantCombinerHelper::forceRitualVariant);

        modEventBus.addListener(this::onCommonSetup);
        modEventBus.addListener(BuildingBridges::onAddPackFinders);
        MinecraftForge.EVENT_BUS.addListener(BuildingBridges::onAddReloadListeners);
        MinecraftForge.EVENT_BUS.addListener(BuildingBridges::onTagsUpdated);

        // All BuildingBridges configs live under config/buildingbridges/ and are named after
        // the mods each one bridges (joined by "-&-", in alphabetical mod order so files sharing
        // a mod-set sort together) followed by the feature, e.g. "alex-mobs-&-naturalist-bears.toml"
        // and "alex-mobs-&-naturalist-cockroaches.toml". One file per feature keeps each spec small
        // and self-describing. Layout has no runtime cost: configs are parsed once at load, then
        // served from memory. Forge auto-creates the subfolder on first run (as Quark does for
        // config/quark/). When a new feature bridges the same mods as an existing file, add it as
        // a new [section] inside that file rather than creating another.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.EnlightendOreDropsConfig.SPEC,
                "buildingbridges/enlightend-ore-drops.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig.SPEC,
                "buildingbridges/endergetic-&-true-ending-dragon-fight.toml");
        // Call of Yucatan x The Dunes: Ancient Gold becomes Ancient Electrum (the pack is only mounted when this is on).
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.AncientElectrumConfig.SPEC,
                "buildingbridges/call-of-yucatan-&-the-dunes-ancient-electrum.toml");
        // Quiet start: Untagged Mobs' startup menu and the starter books from Aether, Alex's Mobs and Tinkers' Construct.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.QuietStartConfig.SPEC,
                "buildingbridges/aether-&-alex-mobs-&-tinkers-construct-&-untagged-mobs-quiet-start.toml");
        // Create Nuclear x Enlightend radiation merge: config and event handlers exist only with both mods.
        if (com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge.modsPresent()) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                    com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig.SPEC,
                    "buildingbridges/create-nuclear-&-enlightend-radiation.toml");
            MinecraftForge.EVENT_BUS.register(
                    com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridgeEvents.class);
        }
        // Create Nuclear x Oh No, More Meteors! weave: its own config and events exist with those two mods (no Enlightend needed).
        if (com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate.modsPresent()) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                    com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig.SPEC,
                    "buildingbridges/create-nuclear-&-onmm-weave.toml");
            MinecraftForge.EVENT_BUS.register(
                    com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveEvents.class);
            // Tells ONMM to drop its own Veyrite Poison floor when the weave's fallout replaces it.
            modEventBus.addListener(com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.VeyriteFallout::sendExposureImc);
        }
        // Mediumcore x Baubley Heart Canisters: yellow and green hearts also restore Mediumcore-lost max health.
        // The config exists always (the HUD preview reads it); the handler only with Mediumcore loaded.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartConfig.SPEC,
                "buildingbridges/mediumcore-&-baubley-heart-canisters.toml");
        if (ModList.get().isLoaded("mediumcore")) {
            MinecraftForge.EVENT_BUS.register(
                    new com.temog.notminelegacy.buildingbridges.compat.mediumcore.MediumcoreHeartBridge());
        }
        // Tinkers' sky slime islands in the Aether: fixed open-sky height band. Config, startup check and mixin only with both mods.
        if (com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands.AetherIslandHeight.modsPresent()) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                    com.temog.notminelegacy.buildingbridges.config.AetherSlimeIslandConfig.SPEC,
                    "buildingbridges/tinkers-construct-&-aether-slime-islands.toml");
            modEventBus.addListener(com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands.AetherIslandHeight::onCommonSetup);
            MinecraftForge.EVENT_BUS.addListener(com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands.AetherIslandHeight::onServerStarted);
        }
        // Wildscapes Illusionist Necklace: escalating durability drain. Config and handlers only with Wildscapes loaded;
        // no Wildscapes class is referenced (the necklace is found by registry id).
        if (ModList.get().isLoaded("wildscapes")) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                    com.temog.notminelegacy.buildingbridges.config.NecklaceDrainConfig.SPEC,
                    "buildingbridges/wildscapes-illusionist-necklace.toml");
            MinecraftForge.EVENT_BUS.register(
                    new com.temog.notminelegacy.buildingbridges.compat.wildscapes.NecklaceDrainBridge());
            com.temog.notminelegacy.buildingbridges.compat.wildscapes.NecklaceSelfTest.register();
        }
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                BearConfig.SPEC, "buildingbridges/alex-mobs-&-naturalist-bears.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                ShibaArmorConfig.SPEC, "buildingbridges/quark-&-vanilla-backport-shiba-armor.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                CockroachConfig.SPEC, "buildingbridges/alex-mobs-&-naturalist-cockroaches.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                FireflyConfig.SPEC, "buildingbridges/naturalist-&-twilight-forest-&-particular-fireflies.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                VultureConfig.SPEC, "buildingbridges/alex-mobs-&-naturalist-vultures.toml");
        // VultureConfig's cross-field invariant check must run AFTER the spec loads, never here.
        // registerConfig() only declares the spec — the values behind it are not readable yet, so
        // calling VultureConfig.validate() at this point threw "IllegalStateException: Cannot get
        // config value before config is loaded" and failed mod loading outright. Listening on the
        // ModConfigEvent parent type covers both Loading and Reloading, so a runtime TOML edit
        // re-checks the invariants too; the listener itself filters on spec identity, since this
        // bus fires for every config registered above.
        modEventBus.addListener(VultureConfig::onConfigLoad);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                FlyConfig.SPEC, "buildingbridges/alex-mobs-&-what-remains-corpse-flies.toml");
        // Same "never validate at registration time" trap as VultureConfig above -- FlyConfig's
        // own validate()/onConfigLoad() javadoc documents the identical
        // "IllegalStateException: Cannot get config value before config is loaded" crash for the
        // same reason (registerConfig() only declares the spec; the backing values aren't
        // readable until Forge actually loads it). Listening on the ModConfigEvent parent type
        // again covers both Loading and Reloading, and onConfigLoad() itself filters on spec
        // identity so it doesn't also fire (redundantly) for every other config on this bus.
        modEventBus.addListener(FlyConfig::onConfigLoad);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                CrowConfig.SPEC, "buildingbridges/alex-mobs-&-what-remains-corpse-crows.toml");
        // CrowConfig defines no cross-field invariant (see its class javadoc) and therefore has
        // no validate()/onConfigLoad() pair to wire up here -- the same "only add the listener
        // when there is actually something to enforce" precedent BearConfig, CockroachConfig and
        // FireflyConfig already follow. Do not add a listener call for a method that doesn't
        // exist.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                TaxTreeGiantCompatConfig.SPEC, "buildingbridges/tax-tree-giant-&-quark-&-regions-unexplored-trees.toml");
        modEventBus.addListener(TaxTreeNaturalizer::onConfigReloading);
        // Fallback vehicle for "Legendary Survival Lite": if the LSO author rejects fork
        // redistribution, the pack ships the official LSO jar plus this bridge instead. Single
        // mod (no "-&-" pairing) — filename follows the same modname+feature shape as
        // generated-effect-swirls.toml. See buildingbridges-lso-bridge.md.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                LsoBridgeConfig.SPEC, "buildingbridges/legendarysurvivaloverhaul-advisories.toml");
        // Shared thermal index hub: spec and wiring exist only with Legendary Survival Lite and Not Mine Legacy both loaded.
        if (com.temog.notminelegacy.buildingbridges.compat.thermalindex.ThermalIndexHub.present()) {
            ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                    com.temog.notminelegacy.buildingbridges.config.ThermalIndexConfig.SPEC,
                    "buildingbridges/legendary-survival-lite-&-not-mine-legacy-thermal-index.toml");
        }
        // Nekoma's Fixed companion bridges. Registered unconditionally like every spec above —
        // Forge requires specs to be declared during construction, and a TOML appearing with the
        // companion absent is the established behaviour here. None of the three has a cross-field
        // invariant, so none gets a ModConfigEvent listener (the CrowConfig precedent above).
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NekomasQuarkConfig.SPEC, "buildingbridges/nekomas-fixed-&-quark-hollow-logs.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NekomasTrialsConfig.SPEC, "buildingbridges/nekomas-fixed-&-new-trials-wildfire.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NekomasBackportConfig.SPEC, "buildingbridges/nekomas-fixed-&-vanilla-backport-content-audit.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NekomasShellPetsConfig.SPEC, "buildingbridges/nekomas-fixed-&-nautilus-shell-pets.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                NmlScaleConfig.SPEC, "buildingbridges/capybara-uam-&-nekomas-fixed-&-not-mine-legacy-scale.toml");
        // Universal spawn framework — mod-agnostic, so it follows the single-name filename shape
        // used by legendarysurvivaloverhaul-advisories.toml rather than a "-&-" mod pairing. Its
        // companion file pairs the two mods the one shipped bridge connects (alphabetical slug
        // order: alex-mobs < deeper-and-darker). Neither gets a ModConfigEvent listener: neither
        // declares a cross-field invariant, so both follow the CrowConfig / NekomasBackportConfig
        // precedent above. And neither value is READ here — the same "registerConfig only declares
        // the spec" trap documented at the VultureConfig call site applies; every spawn-config read
        // happens at SpawnLoader.apply() time or later, long after config load.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                SpawnFrameworkConfig.SPEC, "buildingbridges/spawn-framework.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                SkreecherBridgeConfig.SPEC, "buildingbridges/alex-mobs-&-deeper-and-darker-skreecher.toml");
        // Deep Aether x Overdue Overhauls Reach merge. Registered unconditionally like every spec
        // above — Forge requires specs declared during construction. No key is read here, and no
        // ModConfigEvent listener is needed: there is no cross-field invariant (the CrowConfig
        // precedent above).
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                ReachMergeConfig.SPEC, "buildingbridges/deep-aether-&-overdue-overhauls-reach.toml");
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                CrittersBridgeConfig.SPEC, "buildingbridges/critters-and-companions-&-naturalist-snails-dragonflies.toml");
        // Alex's Mobs + Naturalist native sleepers: sleep sounds, ambient mute, Naturalist sleep-window fix.
        // Registered unconditionally like every spec above; accessors are runtime-safe.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig.SPEC,
                "buildingbridges/alex-mobs-&-naturalist-sleep.toml");
        // CLIENT-type: per-player sleep animation preferences (not synced); filename follows the
        // "mod set + subject" rule, with a -client suffix.
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                SleepAnimationClientConfig.SPEC, "buildingbridges/critters-and-companions-sleep-animations-client.toml");
        // Wave B1: sleep look (native clip, closed eyes) of the Naturalist deer and lizard; CLIENT, not synced.
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig.SPEC,
                "buildingbridges/alex-mobs-&-naturalist-sleep-animations-client.toml");
        // CLIENT: Mediumcore heart-restore preview on the health bar (toggle, default on); not synced.
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                com.temog.notminelegacy.buildingbridges.config.HeartPreviewConfig.SPEC,
                "buildingbridges/heart-preview-client.toml");
        // CLIENT: Mediumcore-faced heart icons, one toggle per mod that draws hearts (default on); not synced.
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT,
                com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartIconConfig.SPEC,
                "buildingbridges/mediumcore-heart-icons-client.toml");
        // In-game config menu: registers the per-bridge master switch specs that the catalog parts declare
        // (config/buildingbridges/toggles/<bridge>.toml). Registration only; no value is read here.
        com.temog.notminelegacy.buildingbridges.configui.ConfigUiBootstrap.onModConstruct(modEventBus);
        if (ModList.get().isLoaded("quark") && ModList.get().isLoaded("vanillabackport")) {
            ShibaWolfArmorHandler.register();
            if (ModList.get().isLoaded("overdueoverhauls")) {
                // Sends OO's Mending pass this provider over InterModComms (JDK/vanilla payload
                // only), so BB imports nothing from OO. OO reads it at InterModProcessEvent, after
                // every mod has finished construction, so load order does not matter.
                OverdueOverhaulsShibaMendingCompat.register();
                LOGGER.debug("[BuildingBridges] Shiba wolf armor handler + OO Mending provider registered");
                // Radius unification: OO present -> its own wolf_armor.mendingSearchRadius is the
                // single source of truth for Shiba Mending radius too. BB's own
                // ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS is fallback-only and not read here.
                LOGGER.debug("[BuildingBridges] Shiba Mending radius in force: overdueoverhauls wolf_armor.mendingSearchRadius (OO present)");
            } else {
                ShibaMendingFallbackHandler.register();
                LOGGER.debug("[BuildingBridges] Shiba wolf armor handler + standalone Mending fallback registered");
                // Radius unification: OO absent -> there is no OO radius to defer to, so BB's own
                // fallback-only key governs. See ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS.
                LOGGER.debug("[BuildingBridges] Shiba Mending radius in force: buildingbridges shiba_armor.mendingSearchRadius (OO absent, fallback-only)");
            }
        }

        // QuarkPickarang{Whoosh,Charge,Flight}Events all import remnantstars classes directly
        // (RemnantStarsSounds / MagicBoomerangItem / EntityMagicBoomerang) to mirror the Magic
        // Boomerang's sound, charge-throw and flight feel onto Quark's Pickarang — both quark
        // AND remnantstars must be loaded or these handler classes fail to load on first use.
        if (ModList.get().isLoaded("quark") && ModList.get().isLoaded("remnantstars")) {
            QuarkPickarangWhooshEvents.register();
            QuarkPickarangChargeEvents.register();
            QuarkPickarangFlightEvents.register();
            LOGGER.debug("[BuildingBridges] Quark Pickarang whoosh + charge-throw + flight-feel event handlers registered");
        } else if (ModList.get().isLoaded("quark")) {
            LOGGER.debug("[BuildingBridges] Quark present but remnantstars absent — Pickarang whoosh/charge/flight bridge skipped (handlers import Magic Boomerang classes)");
        }

        if (ModList.get().isLoaded("alexsmobs")) {
            CockroachSpiderEventHandler.register();
            CockroachBedEventHandler.register();
            AMRhinocerosChargeEvents.register();
            AMRhinocerosCalfHurtEvents.register();
            AMRhinocerosTargetGuardEvents.register();
            AMElephantCalfHurtEvents.register();
            AMEcosystemBehaviorEvents.register();
            AlexsMobsFrogPredationEvents.register();
            LOGGER.debug("[BuildingBridges] Alex's Mobs event handlers registered (cockroach, cockroach bed hiding, rhino charge, rhino calf hurt, rhino target guard, elephant calf hurt, ecosystem behaviors, frog fly hunt)");

            // WhatRemainsFlyCorpseEvents imports whatremains classes directly (CorpseEntity,
            // DecayStage) and wires AMFlyCorpseAttractionGoal (also a whatremains importer) onto
            // every AM fly — split out of the block above so the rest of the AM handlers still
            // register when whatremains is absent (e.g. a pack shipping BuildingBridges without
            // the What Remains death-corpse module). AMSoulVultureCorpseEvents is the same shape
            // (imports whatremains' CorpseEntity/DecayStage directly to wire AMSoulVultureCorpseGoal
            // onto every alexsmobs:soul_vulture) so it shares this same naturalist-independent
            // alexsmobs+whatremains gate rather than getting a second nested block.
            // WhatRemainsCrowCorpseEvents (LB-07) is the same shape again — imports whatremains'
            // CorpseEntity directly (via AMCrowCorpseGoal) to wire that single goal onto every
            // alexsmobs:crow — so it registers from this same gate rather than a new ModList
            // check: crows are Alex's-Mobs-owned, corpses whatremains-owned, exactly the pairing
            // this block already exists for.
            if (ModList.get().isLoaded("whatremains")) {
                WhatRemainsFlyCorpseEvents.register();
                AMSoulVultureCorpseEvents.register();
                WhatRemainsCrowCorpseEvents.register();
                LOGGER.debug("[BuildingBridges] What Remains corpse fly-attraction + soul vulture corpse-feeding + crow corpse-theft bridges registered");
            } else {
                LOGGER.debug("[BuildingBridges] Alex's Mobs present but whatremains absent — corpse fly-attraction + soul vulture corpse-feeding + crow corpse-theft bridges skipped");
            }
        }

        CollisionBridgeHandler.register();
        // Data-driven, mod-agnostic: reads EcosystemSpec sections by registry id only (no
        // compile-time mod classes), so it registers unconditionally like the collision handler.
        EcosystemDefenseEvents.register();
        // Data-driven and mod-agnostic: reads spawn specs by registry id only, with every mod
        // gate expressed inside the spec files themselves. Registers unconditionally, exactly
        // like the collision and ecosystem handlers above — a ModList gate here would be the
        // wrong layer and would disable the framework for every OTHER pack's specs too. Costs one
        // volatile read per spawn-placement check when no spec is armed.
        SpawnGuardEvents.register();
        SpawnDiagnostics.register();
        // Teach the (mod-agnostic) spawn framework what this bridge's gate names mean. The
        // framework only ever resolves a string to a BooleanSupplier; the knowledge that
        // "skreecher.enabled" is a skreecher toggle lives here, at the wiring layer, exactly like
        // every other cross-mod fact in this class. Method references, NOT reads: a ForgeConfigSpec
        // value is not readable during construction (the "Cannot get config value before config is
        // loaded" trap VultureConfig and FlyConfig both document), and deferring the read is also
        // what lets a mid-session TOML edit take effect on the next /reload.
        SpawnConfigGates.register("skreecher.enabled", SkreecherBridgeConfig.ENABLED::get);
        SpawnConfigGates.register("skreecher.applyDeclarativeRemoval", SkreecherBridgeConfig.APPLY_DECLARATIVE_REMOVAL::get);
        SpawnConfigGates.register("skreecher.applyRuntimeLock", SkreecherBridgeConfig.APPLY_RUNTIME_LOCK::get);
        SpawnConfigGates.register("skreecher.addOvercastColumnsSpawn", SkreecherBridgeConfig.ADD_OVERCAST_COLUMNS_SPAWN::get);
        SpawnConfigGates.register("critters.supersedeSnailSpawns",
                () -> CrittersBridgeConfig.bridgeEnabled() && CrittersBridgeConfig.SUPERSEDE_SNAIL_SPAWNS.get());
        SpawnConfigGates.register("critters.supersedeDragonflySpawns",
                () -> CrittersBridgeConfig.bridgeEnabled() && CrittersBridgeConfig.SUPERSEDE_DRAGONFLY_SPAWNS.get());
        // Vanilla entity classes (net.minecraft.world.entity.*) are always on the classpath
        // regardless of which compat mods are installed, so this also registers unconditionally
        // — no ModList compat gate is needed, unlike the AM/Naturalist ecosystem behavior events.
        VanillaEcosystemBehaviorEvents.register();
        // Visible effect identity/ambience sync for ordinary mobs — server-side change detection
        // is unconditional (see EntityEffectVisualSyncTracker's javadoc for why this must NOT be
        // gated on the client-only particle_effects mod being loaded on the server).
        EntityEffectVisualSyncTracker.register();

        // Variant mounted-chest visual bridge (Quark / Ascended Quark / Twilight
        // Forest chests on donkeys, mules and capybara_uam capybaras). Handlers are
        // only registered when at least one chest-provider mod is present; the
        // per-chain item mapping is gated again inside ChestVariantBridge.init().
        if (ModList.get().isLoaded(ChestVariantBridge.QUARK_MODID)
                || ModList.get().isLoaded(ChestVariantBridge.ASCENDED_QUARK_MODID)
                || ModList.get().isLoaded(ChestVariantBridge.TWILIGHT_FOREST_MODID)) {
            VariantChestEvents.register();
            LOGGER.debug("[BuildingBridges] Variant chest event handlers registered");
        }

        if (ModList.get().isLoaded("crittersandcompanions")) {
            com.temog.notminelegacy.buildingbridges.events.CrittersEcosystemBehaviorEvents.register();
            if (ModList.get().isLoaded("naturalist")) {
                com.temog.notminelegacy.buildingbridges.events.LegacyCritterMigration.register();
                com.temog.notminelegacy.buildingbridges.events.CritterSnailBucketBridge.register();
                com.temog.notminelegacy.buildingbridges.events.CritterSnailColourEvents.register();
                com.temog.notminelegacy.buildingbridges.events.CritterDragonflyVariantEvents.register();
                com.temog.notminelegacy.buildingbridges.events.CritterDragonflyDrops.register();
                com.temog.notminelegacy.buildingbridges.events.CritterSnailEggEvents.register();
            }
        }

        // Sleep facing lock: every sleeping mob (BB sleep goal: CAC + AM/Nat, and the observed native sleepers) keeps
        // the yaw it fell asleep with. Mod-agnostic (vanilla Mob fields only), so no ModList gate; the accessor is
        // a method reference read each tick (server config holdFacingWhileAsleep).
        com.temog.notminelegacy.buildingbridges.ecosystem.sleep.SleepFacingLock.register(
                com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig::holdFacingWhileAsleep);

        // Alex's Mobs / Naturalist native sleepers (wave A): sleep sounds + ambient mute driven by the
        // mobs' own isSleeping(). Mod-import-free (registry ids only), enabled per namespace so a missing
        // mod's ids are never watched; one shared Forge listener. Never attaches EcosystemSleepGoal.
        if (ModList.get().isLoaded("alexsmobs")) {
            com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepObserver.enable("alexsmobs");
            // Wave B2: BB sleep cycle (EcosystemSleepGoal) for AM raccoon and tasmanian devil, which never sleep natively.
            com.temog.notminelegacy.buildingbridges.events.AlexsMobsSleepBehaviorEvents.register();
        }
        if (ModList.get().isLoaded("naturalist")) {
            com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepObserver.enable("naturalist");
            // Wave B1: BB sleep cycle (EcosystemSleepGoal) for Naturalist deer and lizard, which never sleep natively.
            com.temog.notminelegacy.buildingbridges.events.NaturalistSleepBehaviorEvents.register();
        }

        if (ModList.get().isLoaded("naturalist")) {
            NaturalistPredationEvents.register();
            com.temog.notminelegacy.buildingbridges.events.NaturalistBearSoapCompatHandler.register();
            NaturalistEcosystemBehaviorEvents.register();
            NaturalistBearCubDeathEvents.register();
            NaturalistBearHurtEvents.register();
            NaturalistBearMountedAttackEvents.register();
            NaturalistBearStandoffEvents.register();
            BuildingBridgesCommands.register();
            MinecraftForge.EVENT_BUS.addListener(BuildingBridges::onHoneyToss);
            LOGGER.debug("[BuildingBridges] Naturalist predation event handler registered");

            // NaturalistBearGrizzlyOverrideHandler's bear-dust ritual shortcut imports remnantstars
            // classes directly (StarwellBlockEntity, EntityFallingStar, RemnantStarsEntities,
            // RitualState) — split out of the block above so the AM-parity-drops + fur-swap
            // handlers still register when Remnant Stars is absent.
            if (ModList.get().isLoaded("remnantstars")) {
                NaturalistBearGrizzlyOverrideHandler.register();
                LOGGER.debug("[BuildingBridges] Naturalist grizzly-override handler registered (AM-parity drops + Remnant Stars bear-dust ritual shortcut)");
            } else {
                LOGGER.debug("[BuildingBridges] Naturalist present but remnantstars absent — grizzly-override handler skipped (ritual shortcut needs Remnant Stars ritual classes)");
            }

            // NaturalistVultureCorpseEvents imports whatremains classes directly (CorpseEntity,
            // DecayStage) to wire NaturalistVultureCorpseGoal onto every naturalist:vulture — split
            // out of the block above so the rest of the Naturalist handlers still register when
            // whatremains is absent (e.g. a pack shipping BuildingBridges without the What Remains
            // death-corpse module).
            if (ModList.get().isLoaded("whatremains")) {
                NaturalistVultureCorpseEvents.register();
                LOGGER.debug("[BuildingBridges] Naturalist vulture corpse-feeding bridge registered");
            } else {
                LOGGER.debug("[BuildingBridges] Naturalist present but whatremains absent — vulture corpse-feeding bridge skipped");
            }
        }

        // Legendary Survival Overhaul (LSO) fallback bridge — temperature modifier
        // DeferredRegister subscription must happen during mod construction (this constructor),
        // not FMLCommonSetupEvent, matching every other DeferredRegister in this module. Gated
        // here (not internally) so LsoIntegration is only ever classloaded when LSO is present.
        if (ModList.get().isLoaded("legendarysurvivaloverhaul")) {
            LsoIntegration.registerModifiers(modEventBus);
            com.temog.notminelegacy.buildingbridges.compat.lso.audit.LsoSereneSeasonsAudit.register();
            LOGGER.debug("[BuildingBridges] LSO temperature modifier DeferredRegister subscribed");
        }

        // Nekoma's Fixed x Quark — hollow-log crawl-through. Nothing to register from here: the
        // behaviour is entirely NekomasHollowLogCrawlMixin's, and BuildingBridgesMixinPlugin gates
        // that mixin on these same two mod ids via EarlyModCheck, so this line and the mixin can
        // never disagree about whether the feature is on.
        if (ModList.get().isLoaded("nekomasfixed") && ModList.get().isLoaded("quark")) {
            LOGGER.info("[buildingbridges] {} bridge active", "hollow-log-crawl");
        }

        // Nekoma's Fixed hollow-log fixes — the termite wood table and the vertical ladder-climb are
        // applied by their two mixins, which BuildingBridgesMixinPlugin gates on the same single mod
        // id; only the break-drop handler registers anything from here.
        if (ModList.get().isLoaded("nekomasfixed")) {
            NekomasHollowLogContentsDrop.register();
            LOGGER.info("[buildingbridges] {} bridge active", "hollow-log-fixes");
            // Nautilus Shell pet pickup: a RightClickBlock listener, so nothing for the mixin plugin to gate.
            NekomasNautilusShellPets.register();
            LOGGER.info("[buildingbridges] {} bridge active", "nautilus-shell-pets");
        }

        // Not Mine Legacy entity scale (/scale) crossing into the capybara's mob carrying. The Nautilus
        // Shell half needs no registration: its listener above reads the same scale data when NML is loaded.
        if (ModList.get().isLoaded("notminelegacy") && ModList.get().isLoaded("capybara_uam")) {
            CapybaraScaleBridge.register();
            LOGGER.info("[buildingbridges] {} bridge active", "capybara-nml-scale");
        }

        // Nekoma's Fixed x New Trials — fortress Wildfire arena rewards + breeze-rod drop. Both are
        // MinecraftForge.EVENT_BUS LootTableLoadEvent listeners, so constructor time is the right
        // registration point (same as CollisionBridgeHandler.register() above). Neither class
        // imports an ntrials type — the key/rod items are resolved by id at event time.
        if (ModList.get().isLoaded("nekomasfixed") && ModList.get().isLoaded("ntrials")) {
            NekomasTrialRewardLoot.register();
            LOGGER.info("[buildingbridges] {} bridge active", "wildfire-trial-rewards");
            NekomasWildfireDropLoot.register();
            LOGGER.info("[buildingbridges] {} bridge active", "wildfire-breeze-drops");
        }

        // Deep Aether x Overdue Overhauls — one Reach enchantment across tools and Aether gloves.
        // Both sides plus everything each depends on (Not Mine Legacy; Aether, AeroBlender; Curios)
        // must be loaded: ReachMergeBridge and ReachMergeHandler import Aether and Curios directly.
        // BuildingBridgesMixinPlugin gates the loot-swap mixin on the same list, so this block and
        // that mixin can never disagree about whether the feature is on.
        if (ReachMergeGate.isOpen()) {
            ReachMergeBridge.register(modEventBus);
            LOGGER.info("[buildingbridges] {} bridge active", "reach-merge");
        } else if (ModList.get().isLoaded(ReachMergeGate.OO_MODID)
                && ModList.get().isLoaded(ReachMergeGate.DEEP_AETHER_MODID)) {
            LOGGER.debug("[BuildingBridges] Reach merge bridge skipped — required mods missing: {}",
                    ReachMergeGate.missing());
        }

        // Meteor rites: Remnant Stars rituals that call an Oh My Meteors meteor (and Oh No, More Meteors! variants).
        // Needs only Remnant Stars and Oh My Meteors; the gate imports nothing from either mod.
        if (MeteorRitesGate.isOpen()) {
            MeteorRitesBridge.register(modEventBus);
            LOGGER.info("[buildingbridges] {} bridge active", "meteor-rites");
        }

        // Sky Ward: Remnant Stars ward ritual hooks (meteor veto, tribute chest) and the AE2 Star Lens highlight. The
        // gate imports nothing from either mod; an older Remnant Stars without SkyWardApi leaves the hooks off.
        if (MeteorWardGate.anyOpen()) {
            MeteorWardBridge.register(modEventBus);
            LOGGER.info("[buildingbridges] {} bridge active", "meteor-ward");
        } else {
            LOGGER.debug("[BuildingBridges] Meteor ward bridge skipped, it needs Remnant Stars with Oh My Meteors or AE2");
        }

        // Sky Stone (AE2) meteor look for Oh No, More Meteors!, sent over InterModComms. The listener itself
        // re-checks that AE2, Oh My Meteors and the variant switch are all on.
        if (ModList.get().isLoaded(MeteorsSkyStoneLook.ONMM_MODID)) {
            MeteorsSkyStoneLook.register(modEventBus);
        }

        // DungeonNowLoading Great Bottle bridge — active only after this constructor has run, and
        // only with DNL plus What Remains (XpVessel/GreatBottleConfig owner) both loaded.
        if (ModList.get().isLoaded("dungeonnowloading") && ModList.get().isLoaded("whatremains")) {
            com.temog.notminelegacy.buildingbridges.compat.dnl.DnlGreatBottleBridge.markBuildingBridgesInitialised();
            LOGGER.info("[buildingbridges] {} bridge active", "dnl-great-bottle");
        }

        LOGGER.info("[BuildingBridges] Initialized — cross-mod bridge features active");
        LOGGER.debug("[BuildingBridges] Firefly bridge status: {}; core={}, full={}",
                FireflyBridgeCompat.describeLoadedFireflyMods(),
                FireflyBridgeCompat.isCoreBlanketLinked(),
                FireflyBridgeCompat.isFullAuditedBlanketLinked());
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new EcosystemLoader());
        event.addListener(new CollisionLoader());
        event.addListener(new SpawnLoader());
    }

    // Tag honey items the moment a player Q-drops them so the bear can distinguish
    // a deliberate player offering from a wild drop (mob loot, beehive spawn, chest, etc.).
    // DevourHoneyGoal.pickUp() reads this tag; without it pickedUpByPlayer stays null → no taming.
    private static void onHoneyToss(ItemTossEvent event) {
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(event.getEntity().getItem())) {
            event.getEntity().getPersistentData()
                .putUUID("bb_honey_dropper", event.getPlayer().getUUID());
        }
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        var registry = ForgeRegistries.ITEMS.tags();
        if (registry == null) return;

        Set<Item> honey = new HashSet<>();
        Set<Item> food  = new HashSet<>();
        Set<Item> berry = new HashSet<>();

        registry.getTag(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS).forEach(honey::add);
        registry.getTag(NaturalistBearDevourHoneyGoal.BEAR_FOOD_ITEMS).forEach(food::add);
        registry.getTag(NaturalistBearDevourHoneyGoal.BEAR_BERRY_ITEMS).forEach(berry::add);

        boolean anyDupe = false;

        for (Item item : honey) {
            var key = ForgeRegistries.ITEMS.getKey(item);
            if (food.contains(item)) {
                LOGGER.warn("[BuildingBridges] Bear tag DUPLICATE: {} is in bear_honey_items AND bear_food_items — priority is HONEY; remove it from bear_food_items", key);
                anyDupe = true;
            }
            if (berry.contains(item)) {
                LOGGER.warn("[BuildingBridges] Bear tag DUPLICATE: {} is in bear_honey_items AND bear_berry_items — priority is HONEY; remove it from bear_berry_items", key);
                anyDupe = true;
            }
        }

        for (Item item : food) {
            if (berry.contains(item)) {
                var key = ForgeRegistries.ITEMS.getKey(item);
                LOGGER.warn("[BuildingBridges] Bear tag DUPLICATE: {} is in bear_food_items AND bear_berry_items — priority is FOOD; remove it from bear_berry_items", key);
                anyDupe = true;
            }
        }

        if (anyDupe) {
            LOGGER.warn("[BuildingBridges] Fix the duplicates above — bears process honey > food > berry in order, so duplicates will only trigger the highest-priority behaviour");
        } else {
            LOGGER.debug("[BuildingBridges] Bear item tag check passed — no duplicates across honey / food / berry tags");
        }
    }

    private static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        Path path = ModList.get().getModFileById(MODID).getFile()
                .findResource("META-INF", "resourcepacks", "buildingbridges_overrides");
        Pack pack = Pack.readMetaAndCreate(
                "buildingbridges:overrides",
                Component.literal("BuildingBridges Overrides"),
                true,
                id -> new PathPackResources(id, path, true),
                PackType.CLIENT_RESOURCES,
                Pack.Position.TOP,
                PackSource.BUILT_IN);
        if (pack != null) event.addRepositorySource(consumer -> consumer.accept(pack));
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        // Custom crafting ingredient that matches a Supplementaries jar containing a silverfish.
        // Must be registered before datapack recipes are parsed (common setup runs first).
        event.enqueueWork(() -> {
            CraftingHelper.register(SilverfishJarIngredient.ID, SilverfishJarIngredient.Serializer.INSTANCE);
            CraftingHelper.register(MobJarIngredient.ID, MobJarIngredient.Serializer.INSTANCE);
            LOGGER.info("[BuildingBridges] Registered custom crafting ingredients: {}, {}", SilverfishJarIngredient.ID, MobJarIngredient.ID);
            // After registries freeze so per-item existence checks are reliable.
            ChestVariantBridge.init();
            // Particle Effects (particle_effects) presence-detection bridge — no registry
            // access needed, but initialised from the same lifecycle point as the other
            // compat bridges for consistency.
            ParticleEffectsBridge.init();
            if (com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge.modsPresent()) {
                com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge.setup();
            }
            // The weave sets up after the merge so the merge's state is known to it.
            if (com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate.modsPresent()) {
                com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate.setup();
            }
            // Legendary Survival Overhaul (LSO) fallback bridge — presence detection + startup
            // advisories only, no gameplay behavior. Same lifecycle point as the other compat
            // bridges above; internally a no-op when legendarysurvivaloverhaul isn't loaded.
            LsoBridge.init();
            if (com.temog.notminelegacy.buildingbridges.compat.thermalindex.ThermalIndexHub.present()) {
                com.temog.notminelegacy.buildingbridges.compat.thermalindex.ThermalIndexHub.setup();
            }
            // LsoIntegration owns everything that needs a real LSO class reference (see its
            // javadoc). Gated HERE at the call site, not internally — the whole point is that
            // LsoIntegration must never be classloaded when LSO is absent.
            if (ModList.get().isLoaded("legendarysurvivaloverhaul")) {
                LsoIntegration.init();
            }
            // Quark Pickarang <-> Magic Boomerang sound bridge — populates RemnantStars'
            // sound-override map once registries are frozen, so RegistryObject<SoundEvent>.get()
            // is safe. Gated HERE rather than relying on the bridge's own internal check: the
            // class body references both RemnantStarsSounds and Quark's QuarkSounds, and per
            // CLAUDE.md's inter-module dependency rule a gate only protects when it keeps the
            // importing class from loading at all — an internal self-gate still loads it. (The
            // bridge keeps its internal checks too, as belt-and-braces for any other caller.)
            if (ModList.get().isLoaded("quark") && ModList.get().isLoaded("remnantstars")) {
                QuarkPickarangSoundBridge.init();
            }
            // Nekoma's Fixed x Vanilla Backport content audit — log-only. Common setup (not the
            // constructor) because it probes ForgeRegistries.ITEMS/ENTITY_TYPES, which is only
            // reliable once registries are frozen, exactly like ChestVariantBridge.init() above.
            // This is the only place the activation line is emitted; NekomasBackportAudit.init()
            // logs its findings, not its own "bridge active" line.
            if (ModList.get().isLoaded("nekomasfixed") && ModList.get().isLoaded("vanillabackport")) {
                NekomasBackportAudit.init();
                LOGGER.info("[buildingbridges] {} bridge active", "backport-content-audit");
            }
            // Nekoma's Fixed x Quark hollow-log unification. Common setup rather than the
            // constructor because the creative/JEI hide resolves Quark's ten hollow-log block ids,
            // which needs frozen registries. Gated HERE at the call site, not inside the class — NekomasHollowLogUnify
            // is the only class in this feature that references Quark and Zeta types, and an internal
            // self-gate would still classload it. Same arrangement as QuarkPickarangSoundBridge above.
            if (ModList.get().isLoaded("nekomasfixed") && ModList.get().isLoaded("quark")) {
                NekomasHollowLogUnify.init();
                LOGGER.info("[buildingbridges] {} bridge active", "hollow-log-unify");
            }
            // Universal spawn framework. Nothing to initialise here — the loader, guard and
            // diagnostics are all wired from the constructor — but the activation marker is
            // emitted from common setup alongside every other one in this method so a single
            // greppable block reports what is wired. Unconditional: the framework is mod-agnostic
            // and always active.
            LOGGER.info("[buildingbridges] {} bridge active", "spawn-framework");
            // Skreecher limiter (alexsmobs x deeperdarker). Double-sided gate so the marker never
            // appears for an inert bridge: with either mod absent the spec is discarded by its own
            // require_mods and the bridge does no work at all. Neither mod id is imported here —
            // Deeper and Darker is reached by ResourceLocation from JSON only.
            if (ModList.get().isLoaded("alexsmobs") && ModList.get().isLoaded("deeperdarker")) {
                LOGGER.info("[buildingbridges] {} bridge active", "skreecher-otherside-lock");
            }
        });
    }

    /**
     * Client-only registration for the Quark Pickarang charge-throw feature. Kept separate from
     * the common {@link QuarkPickarangChargeEvents} registration above (and from
     * {@link com.temog.notminelegacy.buildingbridges.client.BuildingBridgesClientEvents}, which
     * has no compile-time Quark dependency) because {@link QuarkPickarangInputHandler} and
     * {@link QuarkPickarangChargeOverlay} both directly reference Quark's {@code PickarangItem} —
     * that reference must never be resolved on a dedicated server (client-only classes) nor when
     * Quark isn't loaded, so this class is gated on {@code Dist.CLIENT} the same way every other
     * client-only handler in this module is, with an additional {@code ModList} check inside each
     * handler before touching anything Quark-specific.
     */
    @Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class QuarkPickarangClientEvents {

        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            if (ModList.get().isLoaded("alexsmobs")) {
                com.temog.notminelegacy.buildingbridges.client.CrocodileDeathRollCameraEvents.register();
                LOGGER.debug("[BuildingBridges] Alex's Mobs crocodile death-roll camera handler registered");
            }
            if (ModList.get().isLoaded("quark")) {
                QuarkPickarangInputHandler.register();
                LOGGER.debug("[BuildingBridges] Quark Pickarang charge LMB-cancel handler registered");
            }
            // Naturalist bundles midnightlib as a JarInJar dep; midnightlib's own OptionsScreen
            // mixin crashes in this mappings environment — see MidnightLibOptionsFix's javadoc.
            // Checked on either mod's presence, not just midnightlib's, since it's midnightlib's
            // classes specifically that the fix needs and Naturalist is what actually brings it in.
            // Skipped when shuturmod is present — it carries the exact same fix and applies it
            // unconditionally, so only one of the two needs to actually run it. Not gated the other
            // way around (shuturmod requiring BB) on purpose: shuturmod stays a standalone fix for
            // any pack that has Naturalist/midnightlib without BB installed at all.
            if ((ModList.get().isLoaded("midnightlib") || ModList.get().isLoaded("naturalist"))
                    && !ModList.get().isLoaded("shuturmod")) {
                com.temog.notminelegacy.buildingbridges.compat.midnightlib.MidnightLibOptionsFix.apply();
            } else if (ModList.get().isLoaded("shuturmod")) {
                LOGGER.debug("[BuildingBridges] MidnightLib OptionsScreen fix skipped — shuturmod is present and already applies it");
            }
        }

        @SubscribeEvent
        public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
            // Unlike QuarkPickarangInputHandler above, QuarkPickarangChargeOverlay imports
            // remnantstars' MagicBoomerangItem directly (reuses its public charge-quality zone
            // constants so both weapons' HUD bars match) — requires remnantstars too.
            if (ModList.get().isLoaded("quark") && ModList.get().isLoaded("remnantstars")) {
                QuarkPickarangChargeOverlay.registerOverlay(event);
                LOGGER.debug("[BuildingBridges] Quark Pickarang charge HUD overlay registered");
            } else if (ModList.get().isLoaded("quark")) {
                LOGGER.debug("[BuildingBridges] Quark present but remnantstars absent — Pickarang charge HUD overlay skipped");
            }
        }
    }
}
