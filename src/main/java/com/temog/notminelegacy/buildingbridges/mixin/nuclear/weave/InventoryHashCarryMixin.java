package com.temog.notminelegacy.buildingbridges.mixin.nuclear.weave;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveCarry;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Create Nuclear recomputes a player's carried radiation only when the hash of their inventory changes. The hash
 * covers the inventory and armour, not the crafting grids or the cursor, so the weave mixes those stacks in
 * (only while there are any; with none the hash is Create Nuclear's own).
 */
@Pseudo
@Mixin(targets = "net.nuclearteam.createnuclear.foundation.utility.InventoryHashUtil", remap = false)
public abstract class InventoryHashCarryMixin {
    @Shadow
    private static long stackHash(ItemStack stack) {
        throw new AssertionError();
    }

    @Inject(method = "compute(Lnet/minecraft/world/entity/player/Player;)J", at = @At("RETURN"), cancellable = true,
            remap = false, require = 0)
    private static void buildingbridges$carry(Player player, CallbackInfoReturnable<Long> cir) {
        if (!WeaveGate.craftingCarry()) {
            return;
        }
        List<ItemStack> extra = WeaveCarry.extraStacks(player);
        if (extra.isEmpty()) {
            return;
        }
        long hash = cir.getReturnValue();
        for (ItemStack stack : extra) {
            hash = 31L * hash + stackHash(stack);
        }
        cir.setReturnValue(hash);
    }
}
