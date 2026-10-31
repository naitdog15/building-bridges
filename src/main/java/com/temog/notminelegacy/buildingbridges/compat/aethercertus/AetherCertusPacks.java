package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.forgespi.locating.IModFile;
import org.slf4j.Logger;

import java.nio.file.Path;

/**
 * Mounts the aether_certus data pack (SERVER_DATA only: ore loot, worldgen, biome modifier). Mounts
 * only when AE2 and The Aether are both loaded and the kill switch is not false. The loot tables
 * name ae2: items, so they live in this gated pack and never parse without AE2.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AetherCertusPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FOLDER = "aether_certus";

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
}
