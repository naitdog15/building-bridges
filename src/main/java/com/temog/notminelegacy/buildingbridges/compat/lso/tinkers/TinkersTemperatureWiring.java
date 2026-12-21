package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import com.mojang.logging.LogUtils;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

import org.slf4j.Logger;

/**
 * Entry point of the Tinkers temperature bridge. Reached only from {@code ArmourLsoWiring}, behind the checks for LSO, Tinkers' Construct and Tinkers Temog Core,
 * so none of the Tinkers-importing classes is ever loaded without them. Own package, own config: removing the two call sites in {@code ArmourLsoWiring} (and the
 * pull mixin entry) leaves the Armour Temperature bridge exactly as released.
 */
public final class TinkersTemperatureWiring {
    private static final Logger LOGGER = LogUtils.getLogger();

    private TinkersTemperatureWiring() {}

    /** Mod construction: the config file (active mod context is Building Bridges'). */
    public static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, TinkersTemperatureConfig.SPEC, TinkersTemperatureConfig.FILE);
    }

    /** Common setup: the add-on seam, then the damage-share events. */
    public static void init() {
        TinkersAddOn.install();
        MinecraftForge.EVENT_BUS.register(new TinkersShieldEvents());
        // proof that the pull mixin really acts, once the server is up (never switches the lever off unless it SAW no effect)
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.server.ServerStartedEvent e) -> TinkersPullProbe.run(e.getServer()));
        LOGGER.info("[BuildingBridges] Tinkers temperature bridge active (cooling, warmth, heat/frost/temperature immunity)");
    }
}
