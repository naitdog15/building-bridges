package com.temog.notminelegacy.buildingbridges.client.compat.jei;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.events.NaturalistSnailDragonflyEggCreativeHide;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Hides Naturalist snail/dragonfly spawn eggs in JEI when Critters and Companions is loaded. */
@JeiPlugin
public final class CritterNaturalistEggJeiPlugin implements IModPlugin {
    private static final ResourceLocation PLUGIN_ID =
            new ResourceLocation(BuildingBridges.MODID, "jei_hidden_naturalist_eggs");

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_ID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (!NaturalistSnailDragonflyEggCreativeHide.active()) return;
        List<ItemStack> toHide = new ArrayList<>();
        for (ResourceLocation id : NaturalistSnailDragonflyEggCreativeHide.HIDDEN_IDS) {
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item != null && item != net.minecraft.world.item.Items.AIR) toHide.add(new ItemStack(item));
        }
        if (!toHide.isEmpty()) {
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, toHide);
        }
    }
}
