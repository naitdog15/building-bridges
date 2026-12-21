package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Removes Buzzier Bees' bottle items (silverfish, bee, endermite) from every creative tab when
 * Supplementaries is present, so they can't be grabbed from the creative menu. Pairs with
 * {@link SilverfishBottleSuppression} / {@link BuzzierBugBottleSuppression} (in-world obtain) and
 * the JEI plugin (recipe browser).
 *
 * {@link BuildCreativeModeTabContentsEvent} is a MOD-bus event.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SilverfishBottleCreativeHide {

    private static final List<ResourceLocation> BOTTLE_IDS = List.of(
            new ResourceLocation("buzzier_bees", "silverfish_bottle"),
            new ResourceLocation("buzzier_bees", "bee_bottle"),
            new ResourceLocation("buzzier_bees", "endermite_bottle")
    );

    private SilverfishBottleCreativeHide() {}

    @SubscribeEvent
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()) return;
        if (!FireflyBridgeCompat.isSupplementariesLoaded()) return;
        if (!FireflyBridgeCompat.isBuzzierBeesLoaded()) return;

        var entries = event.getEntries();
        List<ItemStack> toRemove = new ArrayList<>();
        for (ResourceLocation id : BOTTLE_IDS) {
            Item bottle = ForgeRegistries.ITEMS.getValue(id);
            if (bottle == null) continue;
            for (var entry : entries) {
                if (entry.getKey().is(bottle)) toRemove.add(entry.getKey());
            }
        }
        toRemove.forEach(entries::remove);
    }
}
