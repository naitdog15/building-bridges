package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.deepaether.ReachMergeLoot;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Deep Aether's Brass Dungeon treasure book is an {@code enchant_randomly} pool listing only
 * {@code deep_aether:gloves_reach}. With the Reach merge bridge active that roll becomes Overdue
 * Overhauls' Reach instead (same 1–3 level range), so the pack ends up with one enchantment.
 *
 * <p>Targets the vanilla loot function rather than Deep Aether's table so it stays correct if that
 * table is edited, and covers any other loot that names the old enchantment. Applied only when
 * every mod the bridge needs is present — see {@code BuildingBridgesMixinPlugin}.
 */
@Mixin(EnchantRandomlyFunction.class)
public abstract class DeepAetherReachLootMixin {

    @ModifyVariable(method = "enchantItem", at = @At("HEAD"), argsOnly = true)
    private static Enchantment notMineLegacy$swapGlovesReach(Enchantment rolled) {
        return ReachMergeLoot.swapGlovesReach(rolled);
    }
}
