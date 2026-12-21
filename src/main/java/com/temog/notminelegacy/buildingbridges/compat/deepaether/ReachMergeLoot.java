package com.temog.notminelegacy.buildingbridges.compat.deepaether;

import com.temog.notminelegacy.buildingbridges.config.ReachMergeConfig;
import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The loot half of "Reach absorbs Deep Aether's Gloves Block Reach". Called by {@code
 * DeepAetherReachLootMixin} for every enchantment an {@code enchant_randomly} loot function is
 * about to apply; imports nothing from either mod, and is only reachable when the mixin was
 * applied, i.e. when every mod in {@link ReachMergeGate} is present.
 *
 * <p>Only the <em>roll</em> is swapped. Books and gloves that already carry the old enchantment are
 * never rewritten.
 */
public final class ReachMergeLoot {

    private ReachMergeLoot() {}

    public static Enchantment swapGlovesReach(Enchantment rolled) {
        // Master off (fail-open until the spec has loaded) keeps Deep Aether's own roll.
        if (!BridgeFlags.isOn(ReachMergeConfig.SPEC, ReachMergeConfig.ENABLED)) return rolled;
        if (!ReachMergeConfig.REPLACE_LOOT_BOOKS.get()) return rolled;

        ResourceLocation id = ForgeRegistries.ENCHANTMENTS.getKey(rolled);
        if (!ReachMergeGate.DEEP_AETHER_GLOVES_REACH.equals(id)) return rolled;

        Enchantment reach = ForgeRegistries.ENCHANTMENTS.getValue(ReachMergeGate.OO_REACH);
        return reach != null ? reach : rolled;
    }
}
