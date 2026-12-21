package com.temog.notminelegacy.buildingbridges.compat.dunes;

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
 * Properties kill-switch for the Dunes cross-mod compat modules. Deliberately independent of
 * the Building Bridges COMMON ForgeConfigSpec. Fail-open: any problem leaves modules enabled.
 */
public final class DunesCompatConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(DunesCompatConfig.class);
    private static final String FILE_NAME = "buildingbridges-dunes-compat.properties";

    private static Properties props;

    private DunesCompatConfig() {}

    public static boolean isEnabled(String id) {
        try {
            Properties p = load();
            if (!masterOn(p)) {
                return false;
            }
            String v = p.getProperty(id + ".enabled");
            if (v == null) {
                return true;
            }
            String t = v.trim();
            if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) {
                LOGGER.warn("[BuildingBridges] invalid value '{}' for {}.enabled, leaving enabled", v, id);
                return true;
            }
            return Boolean.parseBoolean(t);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Dunes compat config check failed for '{}', leaving enabled", id, e);
            return true;
        }
    }

    /**
     * Whole-bridge master switch (top-level {@code enabled} key, shared with {@link DunesRemapConfig}).
     * Missing or invalid = true, so existing files behave exactly as before.
     */
    static boolean masterOn(Properties p) {
        String v = p.getProperty("enabled");
        return v == null || !v.trim().equalsIgnoreCase("false");
    }

    /** True unless the top-level {@code enabled} key is false. Fail-open. */
    public static boolean masterEnabled() {
        try {
            return masterOn(load());
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Drops the cached file so the next read sees an edit made by the config UI. */
    public static synchronized void invalidate() {
        props = null;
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
                for (DunesCompatModule m : DunesCompatModule.ALL) {
                    p.setProperty(m.id() + ".enabled", "true");
                }
                try (OutputStream out = Files.newOutputStream(file)) {
                    p.store(out, "Building Bridges: Dunes cross-mod compat. Set <id>.enabled=false to disable a module.");
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/write {}; Dunes compat stays enabled", FILE_NAME, e);
            p = new Properties();
        }
        props = p;
        return p;
    }
}
