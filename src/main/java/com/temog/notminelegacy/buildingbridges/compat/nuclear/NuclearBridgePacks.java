package com.temog.notminelegacy.buildingbridges.compat.nuclear;

import java.nio.file.Path;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;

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
 * Mounts the nuclear bridge's tags, recipes and names only when Create Nuclear and Enlightend are
 * both loaded: its recipes and tags name items from both mods.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NuclearBridgePacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FOLDER = "nuclear_bridge";
    private static final String WEAVE_FOLDER = "onmm_weave";
    private static final String NITRATE_FOLDER = "nitrate_twilight";

    private NuclearBridgePacks() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (NuclearBridge.modsPresent()) {
            mount(event, FOLDER, "Not Mine Legacy: Create Nuclear x Enlightend");
        }
        if (WeaveGate.modsPresent()) {
            mount(event, WEAVE_FOLDER, "Not Mine Legacy: Create Nuclear x Oh No, More Meteors!");
        }
        if (nitrateTwilightPresent()) {
            mount(event, NITRATE_FOLDER, "Not Mine Legacy: Create Nuclear Nitrate in Twilight Forest");
        }
    }

    /** The Nitrate move needs all three: Create, Create Nuclear and Twilight Forest. Otherwise the original generation stays. */
    private static boolean nitrateTwilightPresent() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded("create") && mods.isLoaded("createnuclear") && mods.isLoaded("twilightforest");
    }

    private static void mount(AddPackFindersEvent event, String folder, String title) {
        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + folder,
                    Component.literal(title),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    event.getPackType(),
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] {} pack not found in jar ({}) - skipping for {}",
                        folder, resourcePath, event.getPackType());
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register {} pack", folder, e);
        }
    }
}
