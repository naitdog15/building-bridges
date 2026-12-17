package com.temog.notminelegacy.buildingbridges.compat.thermalindex;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.ThermalIndexConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * Entry point of the shared thermal index hub: when Legendary Survival Lite and Not Mine Legacy are both loaded, Not Mine
 * Legacy's thermal sources become a provider of Lite's per-chunk index and Not Mine Legacy's ranged scan gets a candidate
 * locator that reads the index.
 *
 * <p>This class imports no Lite or NML type: it is reached only behind {@link #present()}, and everything that touches the
 * other mods lives in {@link NmlThermalAdapter}, which is only loaded from {@link #setup()} and the server events here.
 * Both calls are wrapped so an incompatible companion version (no thermal API in NML, no index in Lite) logs once and leaves
 * both mods running exactly as they do without this hub.
 */
public final class ThermalIndexHub {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String LITE_MODID = "legendarysurvivallite";
    public static final String NML_MODID = "notminelegacy";

    private static boolean wired;
    private static boolean active;

    private ThermalIndexHub() {}

    public static boolean present() {
        ModList mods = ModList.get();
        return mods.isLoaded(LITE_MODID) && mods.isLoaded(NML_MODID);
    }

    /** Whether the provider was registered (false until setup, and when the config or a companion says no). */
    public static boolean isActive() {
        return active;
    }

    /** FMLCommonSetupEvent work. Gated by the caller on {@link #present()}. */
    public static synchronized void setup() {
        if (wired) {
            return;
        }
        wired = true;
        if (!ThermalIndexConfig.NML.get()) {
            LOGGER.info("[buildingbridges] thermal index hub: NML provider disabled by compat.thermalindex.nml");
            return;
        }
        // Older companions without the thermal API: the hub stays off and both mods run exactly as they do without it.
        try {
            ClassLoader loader = ThermalIndexHub.class.getClassLoader();
            Class.forName("com.temog.notminelegacy.api.thermal.ThermalLocators", false, loader);
            Class.forName("com.temog.legendarysurvivallite.index.IndexCandidates", false, loader);
        } catch (ClassNotFoundException e) {
            LOGGER.info("[buildingbridges] thermal index hub: {} has no thermal index API in this version, hub stays off", e.getMessage());
            return;
        }
        try {
            active = NmlThermalAdapter.installProvider();
        } catch (LinkageError | RuntimeException e) {
            LOGGER.warn("[buildingbridges] thermal index hub: companion API not usable, hub stays off ({})", e.toString());
            return;
        }
        if (active) {
            MinecraftForge.EVENT_BUS.addListener(ThermalIndexHub::onServerAboutToStart);
            MinecraftForge.EVENT_BUS.addListener(ThermalIndexHub::onServerStopped);
        }
    }

    private static void onServerAboutToStart(ServerAboutToStartEvent event) {
        try {
            NmlThermalAdapter.registerLocator();
        } catch (LinkageError | RuntimeException e) {
            LOGGER.warn("[buildingbridges] thermal index hub: locator not registered ({})", e.toString());
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        try {
            NmlThermalAdapter.unregisterLocator();
        } catch (LinkageError | RuntimeException e) {
            LOGGER.warn("[buildingbridges] thermal index hub: locator not removed ({})", e.toString());
        }
    }
}
