package com.temog.notminelegacy.buildingbridges.compat.meteors;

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
 * Mounts the AE2 x Oh My Meteors data pack (SERVER_DATA) and its client pack (CLIENT_RESOURCES).
 * Both mount only when the config is enabled and EVERY required mod is loaded.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MeteorsCompatPacks {
    private static final Logger LOGGER = LogUtils.getLogger();

    private MeteorsCompatPacks() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        PackType type = event.getPackType();
        if (type != PackType.SERVER_DATA && type != PackType.CLIENT_RESOURCES) {
            return;
        }
        MeteorsCompatModule module = MeteorsCompatModule.IMPACTS;
        try {
            if (!module.allLoaded()) {
                LOGGER.debug("[BuildingBridges] Meteors compat skipped: {} not all loaded", module.requiredMods());
                return;
            }
            if (!MeteorsCompatConfig.isEnabled()) {
                LOGGER.info("[BuildingBridges] Meteors compat '{}' disabled by config", module.id());
                return;
            }
            boolean server = type == PackType.SERVER_DATA;
            String folder = server ? module.dataPackFolder() : module.clientPackFolder();
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + folder,
                    Component.literal(server ? "Not Mine Legacy: Applied Energistics 2 x Oh My Meteors"
                            : "Not Mine Legacy: Applied Energistics 2 x Oh My Meteors (client look)"),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    type,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Meteors compat pack '{}' not found in jar ({}) - skipping",
                        folder, resourcePath);
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Registered Meteors compat pack '{}' (ae2 {}, ohmymeteors {}) at TOP priority",
                    folder, version("ae2"), version("ohmymeteors"));
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Meteors compat pack ({})", type, e);
        }
    }

    private static String version(String modid) {
        return ModList.get().getModContainerById(modid)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
    }
}
