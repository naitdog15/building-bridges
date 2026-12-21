package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Hides Naturalist's snail and dragonfly spawn eggs from creative tabs when Critters and
 * Companions (which has its own) is also loaded. Items stay registered (/give works).
 * No optional-mod imports; mods are checked via ModList. MOD-bus event.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NaturalistSnailDragonflyEggCreativeHide {

    public static final List<ResourceLocation> HIDDEN_IDS = List.of(
            new ResourceLocation("naturalist", "snail_spawn_egg"),
            new ResourceLocation("naturalist", "dragonfly_spawn_egg")
    );

    private NaturalistSnailDragonflyEggCreativeHide() {}

    public static boolean active() {
        ModList ml = ModList.get();
        return ml != null && ml.isLoaded("naturalist") && ml.isLoaded("crittersandcompanions")
                && CrittersBridgeConfig.bridgeEnabledMirrored();
    }

    @SubscribeEvent
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (!active()) return;
        var entries = event.getEntries();
        List<ItemStack> toRemove = new ArrayList<>();
        for (var entry : entries) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(entry.getKey().getItem());
            if (key != null && HIDDEN_IDS.contains(key)) toRemove.add(entry.getKey());
        }
        toRemove.forEach(entries::remove);
    }
}
