package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Properties kill-switch for the AE2 x Oh My Meteors compat module. Deliberately independent of
 * the Building Bridges COMMON ForgeConfigSpec. Fail-open: any problem leaves the defaults (true).
 */
public final class MeteorsCompatConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsCompatConfig.class);
    private static final String FILE_NAME = "buildingbridges-meteors-compat.properties";

    private static Properties props;

    private MeteorsCompatConfig() {}

    /** Master switch for the whole module (packs and Java hooks). */
    public static boolean isEnabled() {
        return flag("enabled");
    }

    /** Whether the Fluix Researcher's sky stone and press trades are stripped (consumed by the trade event). */
    public static boolean stripFluixResearcherTrades() {
        return flag("stripFluixResearcherTrades");
    }

    private static boolean flag(String key) {
        try {
            String v = load().getProperty(key);
            if (v == null) {
                return true;
            }
            String t = v.trim();
            if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) {
                LOGGER.warn("[BuildingBridges] invalid value '{}' for {}, leaving true", v, key);
                return true;
            }
            return Boolean.parseBoolean(t);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat config check failed for '{}', leaving true", key, e);
            return true;
        }
    }

    private static synchronized Properties load() {
        if (props != null) {
            return props;
        }
        Properties p = new Properties();
        try {
            Path file = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    p.load(in);
                }
            } else {
                p.setProperty("enabled", "true");
                p.setProperty("stripFluixResearcherTrades", "true");
                try (OutputStream out = Files.newOutputStream(file)) {
                    p.store(out, "Building Bridges: Applied Energistics 2 x Oh My Meteors compat. "
                            + "Set enabled=false to disable it; stripFluixResearcherTrades=false keeps the Fluix Researcher's own trades.");
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/write {}; Meteors compat stays enabled", FILE_NAME, e);
            p = new Properties();
        }
        props = p;
        return p;
    }
}
