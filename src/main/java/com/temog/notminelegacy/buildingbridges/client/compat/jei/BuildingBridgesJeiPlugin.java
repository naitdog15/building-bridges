package com.temog.notminelegacy.buildingbridges.client.compat.jei;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.compat.aethercertus.AetherCertusConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompassHide;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.Component;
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
    private static final ResourceLocation METEORITE_COMPASS_ID = new ResourceLocation("ae2", "meteorite_compass");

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
        if (com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle.onShared()
                && FireflyBridgeCompat.isSupplementariesLoaded() && FireflyBridgeCompat.isBuzzierBeesLoaded()) {
            for (ResourceLocation bottleId : BUZZIER_BOTTLE_IDS) {
                Item bottle = ForgeRegistries.ITEMS.getValue(bottleId);
                if (bottle != null) toHide.add(new ItemStack(bottle));
            }
        }

        // The two holystone certus ores are registered even without AE2 or Aether (or with the aether_certus
        // switch off). JEI lists every registered item whatever its creative tab, so hide them explicitly.
        if (!AetherCertusConfig.isEnabled()) {
            toHide.add(new ItemStack(BuildingBridgesBlocks.HOLYSTONE_CERTUS_QUARTZ_ORE_ITEM.get()));
            toHide.add(new ItemStack(BuildingBridgesBlocks.HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE_ITEM.get()));
        }

        // The AE2 x Oh My Meteors compat switches the meteorite compass off (recipe and, with the default
        // config, the villager trade), so it can no longer be obtained. The item stays registered; it is only
        // hidden from JEI here, with the same check the creative tabs use.
        if (MeteorsCompassHide.shouldHide()) {
            Item compass = ForgeRegistries.ITEMS.getValue(METEORITE_COMPASS_ID);
            if (compass != null && compass != net.minecraft.world.item.Items.AIR) {
                toHide.add(new ItemStack(compass));
            }
        }

        // Retired duplicate items listed in config/buildingbridges/retired-items.txt.
        toHide.addAll(com.temog.notminelegacy.buildingbridges.compat.retired.RetiredItemHider.hiddenStacks());

        if (!toHide.isEmpty()) {
            jeiRuntime.getIngredientManager().removeIngredientsAtRuntime(
                    VanillaTypes.ITEM_STACK, toHide);
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // Info pages for the holystone certus ores, only while the aether_certus module is active.
        // The text lives in the lang file (placeholder wording until the user has read it).
        if (!AetherCertusConfig.isEnabled()) {
            return;
        }
        registration.addIngredientInfo(
                new ItemStack(BuildingBridgesBlocks.HOLYSTONE_CERTUS_QUARTZ_ORE_ITEM.get()),
                VanillaTypes.ITEM_STACK,
                Component.translatable("buildingbridges.jei.info.holystone_certus_quartz_ore"));
        registration.addIngredientInfo(
                new ItemStack(BuildingBridgesBlocks.HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE_ITEM.get()),
                VanillaTypes.ITEM_STACK,
                Component.translatable("buildingbridges.jei.info.holystone_charged_certus_quartz_ore"));
    }
}
