package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Shows the holystone certus quartz ores in the Natural Blocks tab only while the aether_certus
 * module is active. The items stay registered either way (/give still works); with the gate false
 * they are simply in no tab, so creative and JEI browsing never show them.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AetherCertusCreativeTab {
    private AetherCertusCreativeTab() {}

    @SubscribeEvent
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.NATURAL_BLOCKS || !AetherCertusConfig.isEnabled()) {
            return;
        }
        event.accept(BuildingBridgesBlocks.HOLYSTONE_CERTUS_QUARTZ_ORE_ITEM);
        event.accept(BuildingBridgesBlocks.HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE_ITEM);
    }
}
