package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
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
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Mounts the additive Dunes cross-compat data packs (SERVER_DATA only). Each module is mounted
 * only when The Dunes and the foreign mod are loaded, the module is enabled in config, and the
 * foreign mod's version matches the pinned version. One module failing never blocks the others.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DunesCompatPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> ACTIVE = new LinkedHashSet<>();

    private DunesCompatPacks() {}

    /** Ids of modules whose pack was mounted. Unmodifiable snapshot view. */
    public static synchronized Set<String> activeModules() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ACTIVE));
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        if (!ModList.get().isLoaded(DunesCompatModule.DUNES_MODID)) {
            LOGGER.debug("[BuildingBridges] The Dunes not loaded - Dunes compat packs skipped");
            return;
        }

        for (DunesCompatModule module : DunesCompatModule.ALL) {
            try {
                if (!ModList.get().isLoaded(module.modid())) {
                    LOGGER.debug("[BuildingBridges] Dunes compat '{}' skipped: {} not loaded",
                            module.id(), module.modid());
                    continue;
                }
                if (!DunesCompatConfig.isEnabled(module.id())) {
                    LOGGER.info("[BuildingBridges] Dunes compat '{}' disabled by config", module.id());
                    continue;
                }
                String version = ModList.get().getModContainerById(module.modid())
                        .map(c -> c.getModInfo().getVersion().toString())
                        .orElse("unknown");
                if (!module.versionMatches(version)) {
                    LOGGER.warn("[BuildingBridges] Dunes compat '{}' skipped: {} version {} != pinned {}",
                            module.id(), module.modid(), version, module.pinnedVersion());
                    continue;
                }

                IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
                Path resourcePath = modFile.findResource("META-INF", "resourcepacks", module.packFolder());
                Pack.ResourcesSupplier supplier = id -> new PathPackResources(id, resourcePath, true);

                Pack pack = Pack.readMetaAndCreate(
                        module.packId(),
                        module.title(),
                        true,
                        supplier,
                        PackType.SERVER_DATA,
                        Pack.Position.TOP,
                        PackSource.BUILT_IN
                );
                if (pack == null) {
                    LOGGER.warn("[BuildingBridges] Dunes compat pack '{}' not found in jar ({}) - skipping",
                            module.id(), resourcePath);
                    continue;
                }

                event.addRepositorySource(consumer -> consumer.accept(pack));
                synchronized (DunesCompatPacks.class) {
                    ACTIVE.add(module.id());
                    if ("dnl".equals(module.id())) DunesTempleSpaceGuard.arm();
                    DunesMonsoonReserveGuard.arm();
                }
                LOGGER.info("[BuildingBridges] Registered Dunes compat pack '{}' ({} {}) at TOP priority",
                        module.id(), module.modid(), version);
            } catch (Exception e) {
                LOGGER.error("[BuildingBridges] Failed to register Dunes compat module '{}'", module.id(), e);
            }
        }
    }
}
