package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import java.nio.file.Files;
import java.nio.file.Path;

import com.mojang.logging.LogUtils;

import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import org.slf4j.Logger;

/**
 * Dev self-test of the Armour Temperature bridge, INERT unless the environment variable BB_ARMOUR_SELFTEST names a variant label.
 * Runs once the dedicated server has started, prints one "BBARMOUR-RESULT" line and stops the server. LSO-free: with LSO present it calls
 * {@code impl.ArmourLsoSelfTest} reflectively, so this class never loads an LSO type. Never active in a normal install.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class ArmourTemperatureSelfTest {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ArmourTemperatureSelfTest() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        String label = System.getenv("BB_ARMOUR_SELFTEST");
        if (label == null || label.isBlank()) {
            return;
        }
        MinecraftServer server = event.getServer();
        String result;
        try {
            if (ArmourTemperatureState.lsoLoaded()) {
                result = (String) Class.forName("com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl.ArmourLsoSelfTest")
                        .getMethod("run", MinecraftServer.class, boolean.class)
                        .invoke(null, server, ModList.get().isLoaded("legendarysurvivallite"));
                if (ModList.get().isLoaded("tconstruct") && ModList.get().isLoaded("tinkers_temog_core")) {
                    result = result + " || " + (String) Class.forName("com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersLsoSelfTest")
                            .getMethod("run", MinecraftServer.class).invoke(null, server);
                }
            } else {
                result = noLso();
            }
        } catch (Throwable t) {
            LOGGER.error("[BuildingBridges] armour self-test crashed", t);
            Throwable c = t.getCause() != null ? t.getCause() : t;
            result = "FAIL exception " + c;
        }
        LOGGER.info("BBARMOUR-RESULT {} {}", label.trim(), result);
        server.halt(false);
    }

    /** Without LSO: the bridge must be inert and harmless. */
    private static String noLso() throws Exception {
        StringBuilder sb = new StringBuilder();
        boolean ok = true;
        int entries = ArmourTemperatureTable.table().size();
        sb.append("tableEntries=").append(entries);
        var chain = net.minecraft.world.item.Items.CHAINMAIL_CHESTPLATE;
        ok &= ArmourTemperatureTable.describe(new net.minecraft.world.item.ItemStack(chain)) == null;
        sb.append(" describeNull=").append(ok);
        boolean lsoClassPresent;
        try {
            Class.forName("sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability", false, ArmourTemperatureSelfTest.class.getClassLoader());
            lsoClassPresent = true;
        } catch (ClassNotFoundException e) {
            lsoClassPresent = false;
        }
        ok &= !lsoClassPresent;
        Path cfg = FMLPaths.CONFIGDIR.get().resolve("buildingbridges").resolve("lso-armour-temperature.toml");
        boolean cfgExists = Files.exists(cfg);
        ok &= !cfgExists;
        sb.append(" lsoClassPresent=").append(lsoClassPresent).append(" configFileCreated=").append(cfgExists);
        ok &= ArmourOutfit.of(null) == ArmourOutfit.NONE;
        return (ok ? "PASS" : "FAIL") + " noLso " + sb;
    }
}
