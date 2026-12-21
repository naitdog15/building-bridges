package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.temog.notminelegacy.buildingbridges.config.toggle.NekomasBundleDyesToggle;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Lets Nekoma's Fixed's four extra dyes and bundles (amber, aqua, indigo, maroon) ride Vanilla
 * Backport's bundle dyeing recipe instead of living beside it.
 *
 * <p>Vanilla Backport's {@code BundleColoring} only knows its sixteen vanilla colours: it refuses a
 * bundle it did not register, and for a Nekoma dye (a {@code DyeItem} borrowing the nearest vanilla
 * colour) it would hand back the nearest vanilla bundle. This resolves the pairing by registry id,
 * {@code nekomasfixed:<colour>_dye} to {@code nekomasfixed:<colour>_bundle}, so nothing here
 * references Nekoma's Fixed classes and a fifth colour added there is picked up automatically.
 */
public final class NekomasBundleBridge {

    private static final String NEKOMAS_NAMESPACE = "nekomasfixed";
    private static final String DYE_SUFFIX = "_dye";
    private static final String BUNDLE_SUFFIX = "_bundle";
    private static final TagKey<Item> BUNDLES =
            TagKey.create(Registries.ITEM, new ResourceLocation("minecraft", "bundles"));

    private NekomasBundleBridge() {}

    /** A Nekoma bundle (a {@code nekomasfixed:*_bundle} item in {@code #minecraft:bundles}). */
    public static boolean isNekomasBundle(Item item) {
        return NekomasBundleDyesToggle.on() && identifiesAsNekomasBundle(item);
    }

    /** Registry identification only, with no toggle gate. */
    private static boolean identifiesAsNekomasBundle(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        return key != null
                && NEKOMAS_NAMESPACE.equals(key.getNamespace())
                && key.getPath().endsWith(BUNDLE_SUFFIX)
                && item.builtInRegistryHolder().is(BUNDLES);
    }

    /** The Nekoma bundle for a Nekoma dye, or null when {@code dye} is not one of the four. */
    public static Item bundleForDye(DyeItem dye) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(dye);
        if (key == null || !NEKOMAS_NAMESPACE.equals(key.getNamespace()) || !key.getPath().endsWith(DYE_SUFFIX)) {
            return null;
        }
        String colour = key.getPath().substring(0, key.getPath().length() - DYE_SUFFIX.length());
        Item bundle = ForgeRegistries.ITEMS.getValue(new ResourceLocation(NEKOMAS_NAMESPACE, colour + BUNDLE_SUFFIX));
        return bundle != null && bundle != Items.AIR && isNekomasBundle(bundle) ? bundle : null;
    }

    /**
     * The dyed result when the grid is one bundle plus one Nekoma dye (contents are carried over),
     * or null to let Vanilla Backport's own result stand.
     */
    public static ItemStack assemble(CraftingContainer container) {
        if (!NekomasBundleDyesToggle.on()) {
            return null;
        }
        ItemStack bundle = ItemStack.EMPTY;
        DyeItem dye = null;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof DyeItem dyeItem) {
                dye = dyeItem;
            } else if (stack.is(BUNDLES)) {
                bundle = stack;
            }
        }
        if (bundle.isEmpty() || dye == null) {
            return null;
        }
        Item target = bundleForDye(dye);
        if (target == null) {
            return null;
        }
        ItemStack result = target.getDefaultInstance();
        if (bundle.hasTag()) {
            result.setTag(bundle.getTag().copy());
        }
        return result;
    }

    /** The four Nekoma bundles, for appending to Vanilla Backport's bundle creative tab. */
    public static List<ItemStack> creativeBundles() {
        List<ItemStack> out = new ArrayList<>();
        if (!NekomasBundleDyesToggle.onShared()) {
            return out;
        }
        for (Item item : ForgeRegistries.ITEMS) {
            if (identifiesAsNekomasBundle(item)) {
                out.add(new ItemStack(item));
            }
        }
        return out;
    }
}
