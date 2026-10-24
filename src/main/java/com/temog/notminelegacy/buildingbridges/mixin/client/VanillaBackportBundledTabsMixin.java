package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasBundleBridge;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Sweeps Nekoma's Fixed's four extra bundles into Vanilla Backport's "Bundles of Bravery" bundled
 * creative tab, after its sixteen vanilla colours. The tab is identified by its title key so
 * this never touches the tab registry's static initialiser. Gated on both mods in the plugin.
 */
@Mixin(targets = "com.blackgear.vanillabackport.client.api.bundled_tabs.BundledTabs", remap = false)
public abstract class VanillaBackportBundledTabsMixin {

    private static final String BUNDLES_TAB_TITLE = "bundled_tab.bundles_of_bravery.title";

    @Shadow(remap = false) @Final private Component tooltip;
    @Shadow(remap = false) @Final private List<ItemStack> displayItems;

    @Inject(method = "populate(Lnet/minecraft/core/HolderLookup$Provider;)V", at = @At("TAIL"), remap = false, require = 0)
    private void buildingbridges$appendNekomasBundles(HolderLookup.Provider provider, CallbackInfo ci) {
        if (!(this.tooltip.getContents() instanceof TranslatableContents contents)
                || !BUNDLES_TAB_TITLE.equals(contents.getKey())) {
            return;
        }
        for (ItemStack stack : NekomasBundleBridge.creativeBundles()) {
            boolean present = false;
            for (ItemStack existing : this.displayItems) {
                if (ItemStack.isSameItem(existing, stack)) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                this.displayItems.add(stack);
            }
        }
    }
}
