package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Lists the holystone certus quartz ores in the vanilla Natural Blocks tab and in The Aether's own
 * Natural Blocks tab, only while the aether_certus module is active. The Aether tab is matched by its
 * registry id ({@code aether:natural_blocks}), so no Aether class is referenced.
 *
 * The items stay registered either way (/give still works); with the gate false they are in no creative
 * tab. This class does not touch JEI: JEI lists every registered item whatever its tab, so the JEI
 * plugin hides the two ores separately when the module is off.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AetherCertusCreativeTab {
    private static final ResourceKey<CreativeModeTab> AETHER_NATURAL_BLOCKS =
            ResourceKey.create(Registries.CREATIVE_MODE_TAB, new ResourceLocation("aether", "natural_blocks"));

    private AetherCertusCreativeTab() {}

    @SubscribeEvent
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        ResourceKey<CreativeModeTab> tab = event.getTabKey();
        if (!tab.equals(CreativeModeTabs.NATURAL_BLOCKS) && !tab.equals(AETHER_NATURAL_BLOCKS)) {
            return;
        }
        if (!AetherCertusConfig.isEnabled()) {
            return;
        }
        event.accept(BuildingBridgesBlocks.HOLYSTONE_CERTUS_QUARTZ_ORE_ITEM);
        event.accept(BuildingBridgesBlocks.HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE_ITEM);
    }
}
