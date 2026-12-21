package com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.registries.DeferredRegister;

import org.slf4j.Logger;

import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureResistance;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.api.temperature.AttributeModifierBase;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;

/**
 * Registration of the Armour Temperature bridge into LSO's own registries. Only reached from {@code LsoIntegration}, behind the
 * LSO gate, so it is never classloaded without LSO. Entries are added during mod construction (a DeferredRegister only sees
 * entries added before it is subscribed).
 */
public final class ArmourLsoWiring {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NAMESPACE = "buildingbridges";

    private static final DeferredRegister<AttributeModifierBase> ITEM_ATTRIBUTES =
            DeferredRegister.create(TemperatureModifierRegistry.ITEM_ATTRIBUTE_MODIFIERS_RESOURCE, NAMESPACE);

    private ArmourLsoWiring() {}

    /** Mod construction, behind the LSO gate. */
    public static void register(IEventBus modEventBus) {
        // Called from BuildingBridges' constructor behind the LSO gate, so the active mod context is BB's: the config file exists only with LSO.
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON,
                com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig.SPEC,
                com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig.FILE);
        ITEM_ATTRIBUTES.register("armour_protection", ArmourProtectionModifier::new);
        ITEM_ATTRIBUTES.register(modEventBus);
        // Tinkers temperature add-on: only with Tinkers' Construct AND Tinkers Temog Core (its marker modifiers); own package, own config
        if (net.minecraftforge.fml.ModList.get().isLoaded("tconstruct") && net.minecraftforge.fml.ModList.get().isLoaded("tinkers_temog_core")) {
            com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersTemperatureWiring.register();
        }
    }

    /** Common setup, behind the LSO gate: LSO item data for the table. The target shift is a mixin (LsoArmourTargetMixin), nothing to register. */
    public static void init() {
        ArmourTemperatureState.lsoData = id -> {
            JsonTemperatureResistance r = TemperatureDataManager.getItem(id);
            return r == null ? null : new float[] {r.coldResistance, r.heatResistance};
        };
        if (net.minecraftforge.fml.ModList.get().isLoaded("tconstruct") && net.minecraftforge.fml.ModList.get().isLoaded("tinkers_temog_core")) {
            com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersTemperatureWiring.init();
        }
        // proof that the mixins really act, once the server is up (see ArmourLsoProbe: harmless, never switches a lever off unless it SAW no effect)
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStartedEvent e) -> ArmourLsoProbe.run(e.getServer()));
    }
}
