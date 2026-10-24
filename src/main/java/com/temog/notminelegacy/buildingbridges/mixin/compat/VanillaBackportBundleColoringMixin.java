package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasBundleBridge;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Makes Vanilla Backport's bundle dyeing recipe the one path for Nekoma's Fixed's four extra
 * bundle colours too: its {@code isBundle} gate accepts them as inputs, and a Nekoma dye yields the
 * matching Nekoma bundle instead of the nearest vanilla one. Gated on both mods in the plugin;
 * {@code remap = false} because both targets are Vanilla Backport methods, and {@code require = 0}
 * so a Vanilla Backport rename degrades to Nekoma's own recipes instead of failing the config.
 */
@Mixin(targets = "com.blackgear.vanillabackport.common.api.modules.bundle_ui.BundleColoring", remap = false)
public abstract class VanillaBackportBundleColoringMixin {

    @Inject(method = "isBundle(Lnet/minecraft/world/item/Item;)Z", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private static void buildingbridges$acceptNekomasBundles(Item item, CallbackInfoReturnable<Boolean> cir) {
        if (NekomasBundleBridge.isNekomasBundle(item)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "assemble(Lnet/minecraft/world/inventory/CraftingContainer;Lnet/minecraft/core/RegistryAccess;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void buildingbridges$nekomasDyeResult(CraftingContainer container, RegistryAccess access,
                                                  CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = NekomasBundleBridge.assemble(container);
        if (result != null) {
            cir.setReturnValue(result);
        }
    }
}
