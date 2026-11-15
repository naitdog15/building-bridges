package com.temog.notminelegacy.buildingbridges.compat.trims;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * Deep Aether's skyjade and stratus trim materials declare {@code override_armor_materials} keyed by its own
 * armour materials ({@code skyjade}, {@code stratus_ingot}). The 1.20.1 codec only accepts vanilla
 * {@code ArmorMaterials} names there, so the overrides are dropped and skyjade-on-skyjade / stratus-on-stratus
 * use the base palette (nearly invisible). Deep Aether ships and stitches {@code skyjade_darker} and
 * {@code stratus_darker}; this registers them through Blueprint's trim API, the same way the Dunes does
 * for electrum. Reflective and optional (no Deep Aether or Blueprint import); client only; gated on
 * {@link TrimBridgeConfig#DEEP_AETHER_DARKER}.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class DeepAetherTrimOverrides {
    private static final Logger LOGGER = LogUtils.getLogger();

    private DeepAetherTrimOverrides() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        if (!ModList.get().isLoaded("deep_aether") || !ModList.get().isLoaded("blueprint")
                || !TrimBridgeConfig.isEnabled(TrimBridgeConfig.DEEP_AETHER_DARKER)) {
            return;
        }
        event.enqueueWork(() -> {
            register("skyjade", "skyjade_helmet", "skyjade_darker");
            register("stratus", "stratus_helmet", "stratus_darker");
        });
    }

    private static void register(String trimMaterial, String armourItem, String palette) {
        try {
            Item item = BuiltInRegistries.ITEM.get(new ResourceLocation("deep_aether", armourItem));
            if (!(item instanceof ArmorItem armour)) {
                LOGGER.info("[BuildingBridges] deep_aether:{} is not an armour item; {} darker trim palette skipped", armourItem, trimMaterial);
                return;
            }
            ArmorMaterial material = armour.getMaterial();
            Class<?> api = Class.forName("com.teamabnormals.blueprint.core.api.BlueprintTrims");
            Method m = api.getMethod("registerArmorMaterialOverrides", ResourceKey.class, Map.class);
            ResourceKey<TrimMaterial> key = ResourceKey.create(Registries.TRIM_MATERIAL, new ResourceLocation("deep_aether", trimMaterial));
            m.invoke(null, key, Map.of(material, palette));
            LOGGER.info("[BuildingBridges] registered Deep Aether {} trim palette override ({} armour -> {}) via Blueprint",
                    trimMaterial, material.getName(), palette);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] could not register Deep Aether {} darker trim palette override: {}", trimMaterial, e.toString());
        }
    }
}
