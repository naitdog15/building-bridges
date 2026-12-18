package com.temog.notminelegacy.buildingbridges.compat.coy;

import java.nio.file.Path;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.config.AncientElectrumConfig;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.forgespi.locating.IModFile;

/**
 * Mounts the Ancient Electrum pack when Call of Yucatan and The Dunes are both loaded and the config allows it:
 * Kukulkan's two gold ritual transmutations take Electrum, the Ancient Gold names read Ancient Electrum, and the
 * Ancient Gold Ingot is taken out of the forge:ingots/gold tag.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AncientElectrumPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FOLDER = "coy_electrum";

    private AncientElectrumPacks() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        ModList mods = ModList.get();
        if (mods == null || !mods.isLoaded("call_of_yucutan") || !mods.isLoaded("thedunes") || !enabled()) {
            return;
        }
        try {
            IModFile modFile = mods.getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", FOLDER);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + FOLDER,
                    Component.literal("Not Mine Legacy: Ancient Electrum"),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    event.getPackType(),
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] {} pack not found in jar ({}) - skipping for {}",
                        FOLDER, resourcePath, event.getPackType());
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register {} pack", FOLDER, e);
        }
    }

    private static boolean enabled() {
        try {
            return AncientElectrumConfig.ENABLED.get();
        } catch (IllegalStateException configNotLoaded) {
            return true;
        }
    }
}
