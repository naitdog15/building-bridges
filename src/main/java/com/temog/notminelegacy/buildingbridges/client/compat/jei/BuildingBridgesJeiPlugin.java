package com.temog.notminelegacy.buildingbridges.client.compat.jei;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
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

@JeiPlugin
public final class BuildingBridgesJeiPlugin implements IModPlugin {
    private static final ResourceLocation PLUGIN_ID =
            new ResourceLocation(BuildingBridges.MODID, "jei_hidden_items");
    private static final ResourceLocation FIREFLY_PARTICLE_SPAWNER_ID =
            new ResourceLocation("twilightforest", "firefly_particle_spawner");
    private static final List<ResourceLocation> BUZZIER_BOTTLE_IDS = List.of(
            new ResourceLocation("buzzier_bees", "silverfish_bottle"),
            new ResourceLocation("buzzier_bees", "bee_bottle"),
            new ResourceLocation("buzzier_bees", "endermite_bottle")
    );

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_ID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        List<ItemStack> toHide = new ArrayList<>();

        Item fireflyParticleSpawner = ForgeRegistries.ITEMS.getValue(FIREFLY_PARTICLE_SPAWNER_ID);
        if (fireflyParticleSpawner != null) {
            toHide.add(new ItemStack(fireflyParticleSpawner));
        }

        // Hide Buzzier Bees' mob bottles — all three replaced by Supplementaries jars.
        if (FireflyBridgeCompat.isSupplementariesLoaded() && FireflyBridgeCompat.isBuzzierBeesLoaded()) {
            for (ResourceLocation bottleId : BUZZIER_BOTTLE_IDS) {
                Item bottle = ForgeRegistries.ITEMS.getValue(bottleId);
                if (bottle != null) toHide.add(new ItemStack(bottle));
            }
        }

        if (!toHide.isEmpty()) {
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(
                    VanillaTypes.ITEM_STACK, toHide);
        }
    }
}
