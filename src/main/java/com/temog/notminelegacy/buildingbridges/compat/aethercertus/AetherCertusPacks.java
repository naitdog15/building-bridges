package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.forgespi.locating.IModFile;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Mounts the aether_certus data pack (SERVER_DATA only: ore loot, worldgen, biome modifier). Mounts
 * only when AE2 and The Aether are both loaded and the kill switch is not false. The loot tables
 * name ae2: items, so they live in this gated pack and never parse without AE2.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AetherCertusPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FOLDER = "aether_certus";
    /** A vanilla item that is always present once the item registry is filled. */
    private static final ResourceLocation SENTINEL = new ResourceLocation("minecraft", "stone");
    /** The ae2 items the pack's two ore loot tables drop. */
    private static final List<ResourceLocation> REQUIRED_ITEMS = List.of(
            new ResourceLocation("ae2", "certus_quartz_crystal"),
            new ResourceLocation("ae2", "charged_certus_quartz_crystal"));

    private AetherCertusPacks() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        try {
            if (!AetherCertusConfig.isEnabled()) {
                LOGGER.debug("[BuildingBridges] aether_certus skipped: ae2/aether not loaded or disabled by config");
                return;
            }
            List<String> missing = missingRegistryIds();
            if (!missing.isEmpty()) {
                LOGGER.warn("[BuildingBridges] aether_certus pack skipped: missing registry ids {} (the ore loot tables name them)", missing);
                return;
            }
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", FOLDER);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + FOLDER,
                    Component.literal("Not Mine Legacy: Applied Energistics 2 x Aether certus ore"),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    PackType.SERVER_DATA,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] aether_certus pack not found in jar ({}) - skipping", resourcePath);
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Registered aether_certus pack at TOP priority");
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register aether_certus pack", e);
        }
    }

    /**
     * Item ids the pack's loot tables drop that are not in the item registry. Returns an empty list when the
     * registry does not look filled yet (the vanilla sentinel is absent), so an early event can never cause a
     * false skip.
     */
    private static List<String> missingRegistryIds() {
        List<String> missing = new ArrayList<>();
        try {
            if (!ForgeRegistries.ITEMS.containsKey(SENTINEL)) {
                LOGGER.debug("[BuildingBridges] Registries not filled yet; skipping aether_certus id check");
                return missing;
            }
            for (ResourceLocation id : REQUIRED_ITEMS) {
                if (!ForgeRegistries.ITEMS.containsKey(id)) {
                    missing.add(id.toString());
                }
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] aether_certus registry id check failed; mounting anyway", e);
            missing.clear();
        }
        return missing;
    }
}
