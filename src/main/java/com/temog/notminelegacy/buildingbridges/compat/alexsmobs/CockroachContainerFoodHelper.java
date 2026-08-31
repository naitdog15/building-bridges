package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class CockroachContainerFoodHelper {
    public static final TagKey<Item> CONTAINER_FOODS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(BuildingBridges.MODID, "cockroach_container_foods"));

    private CockroachContainerFoodHelper() {}

    public static boolean isContainerFood(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.isEdible() || stack.is(CONTAINER_FOODS)) {
            return true;
        }

        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (itemId == null) {
            return false;
        }

        for (String configured : CockroachConfig.CONTAINER_FOOD_ITEMS.get()) {
            if (itemId.equals(ResourceLocation.tryParse(configured))) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasContainerFood(Container container) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (isContainerFood(container.getItem(slot))) {
                return true;
            }
        }
        return false;
    }
}
