package com.temog.notminelegacy.buildingbridges.client.configui;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;

/**
 * Client entry points on the MOD bus: the Mods-list "Config" button and the open-config key mapping.
 * Nothing here reads a config value or builds the catalog; the list screen does that lazily when opened.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConfigUiClientSetup {
    private static final Logger LOG = LogUtils.getLogger();

    private ConfigUiClientSetup() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                ModList.get().getModContainerById(BuildingBridges.MODID).ifPresent(c -> c.registerExtensionPoint(
                        ConfigScreenHandler.ConfigScreenFactory.class,
                        () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new BridgeListScreen(parent))));
            } catch (RuntimeException e) {
                LOG.warn("[BuildingBridges] could not register the config screen in the Mods list", e);
            }
        });
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(ConfigUiKeys.OPEN);
    }
}
