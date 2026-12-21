package com.temog.notminelegacy.buildingbridges.client.configui;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Item icons for bridge rows and buttons. Looks the id up in the item registry and falls back to a book.
 * Stacks are cached per id and must be treated as read-only by callers.
 */
public final class ConfigUiIcons {
    private static final String FALLBACK_ID = "minecraft:book";
    private static final Map<String, ItemStack> CACHE = new ConcurrentHashMap<>();

    private ConfigUiIcons() {}

    public static ItemStack stack(String itemId) {
        String key = itemId == null ? FALLBACK_ID : itemId;
        return CACHE.computeIfAbsent(key, ConfigUiIcons::resolve);
    }

    private static ItemStack resolve(String itemId) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(itemId);
            if (rl != null && ForgeRegistries.ITEMS.containsKey(rl)) {
                Item item = ForgeRegistries.ITEMS.getValue(rl);
                // A miss returns AIR (the registry default), never null; treat both as a miss.
                if (item != null && item != Items.AIR) return new ItemStack(item);
            }
        } catch (RuntimeException ignored) {
            // A malformed id must never break a screen; fall through to the book.
        }
        return new ItemStack(Items.BOOK);
    }
}
