package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Keeps Twilight Forest's old firefly particle spawner out of normal browsing.
 * Building Bridges uses live fireflies plus Particular particles instead.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FireflyCreativeVisibilityHandler {
    private static final ResourceLocation FIREFLY_PARTICLE_SPAWNER_ID =
            new ResourceLocation("twilightforest", "firefly_particle_spawner");

    private static Item fireflyParticleSpawner;

    private FireflyCreativeVisibilityHandler() {}

    @SubscribeEvent
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        Item hiddenItem = resolveFireflyParticleSpawner();
        if (hiddenItem == null) {
            return;
        }

        List<ItemStack> stacksToRemove = new ArrayList<>();
        for (var entry : event.getEntries()) {
            ItemStack stack = entry.getKey();
            if (stack.is(hiddenItem)) {
                stacksToRemove.add(stack);
            }
        }
        for (ItemStack stack : stacksToRemove) {
            event.getEntries().remove(stack);
        }
    }

    private static Item resolveFireflyParticleSpawner() {
        if (fireflyParticleSpawner == null) {
            fireflyParticleSpawner = ForgeRegistries.ITEMS.getValue(FIREFLY_PARTICLE_SPAWNER_ID);
        }
        return fireflyParticleSpawner;
    }
}
