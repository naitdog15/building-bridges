package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/**
 * Gate for the aether_certus module (certus quartz ores in Aether holystone). Active only when both
 * Applied Energistics 2 and The Aether are loaded and the module's own kill switch is not false.
 *
 * The switch lives in {@code config/buildingbridges-aether-certus-compat.properties}, key
 * {@code enabled}. The file is written with a comment the first time the module is checked while both
 * mods are loaded. Fail-open: a missing key, bad value or unreadable file means enabled.
 *
 * Older builds read {@code aether_certus.enabled} from {@code config/buildingbridges-dunes-compat.properties}.
 * When this module's own key is missing, that old key is read once (the Dunes file is only read, never
 * created) and a value of false is carried over into the new file.
 */
public final class AetherCertusConfig {
    public static final String MODULE_ID = "aether_certus";

    private static final Logger LOGGER = LoggerFactory.getLogger(AetherCertusConfig.class);
    private static final String FILE_NAME = "buildingbridges-aether-certus-compat.properties";
    private static final String LEGACY_FILE_NAME = "buildingbridges-dunes-compat.properties";
    private static final String LEGACY_KEY = MODULE_ID + ".enabled";
    private static final String KEY = "enabled";

    private static Properties props;

    private AetherCertusConfig() {}

    /** Drops the cached properties so the next read reloads the file. Called by the config UI after it rewrites the file. */
    public static synchronized void invalidate() {
        props = null;
    }

    /** True when ae2 and aether are both loaded and the kill switch has not been turned off. */
    public static boolean isEnabled() {
        ModList mods = ModList.get();
        return mods != null
                && mods.isLoaded("ae2")
                && mods.isLoaded("aether")
                && switchOn();
    }

    private static boolean switchOn() {
        try {
            String v = load().getProperty(KEY);
            if (v == null) {
                return true;
            }
            String t = v.trim();
            if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) {
                LOGGER.warn("[BuildingBridges] invalid value '{}' for {} in {}, leaving enabled", v, KEY, FILE_NAME);
                return true;
            }
            return Boolean.parseBoolean(t);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] aether_certus config check failed, leaving enabled", e);
            return true;
        }
    }

    private static synchronized Properties load() {
        if (props != null) {
            return props;
        }
        Properties p = new Properties();
        try {
            Path dir = FMLPaths.CONFIGDIR.get();
            Path file = dir.resolve(FILE_NAME);
            boolean existed = Files.exists(file);
            if (existed) {
                try (InputStream in = Files.newInputStream(file)) {
                    p.load(in);
                }
            }
            if (p.getProperty(KEY) == null) {
                boolean legacyOff = legacySwitchIsOff(dir.resolve(LEGACY_FILE_NAME));
                String value = legacyOff ? "false" : "true";
                if (legacyOff) {
                    LOGGER.info("[BuildingBridges] Carrying over {}=false from {} into {}",
                            LEGACY_KEY, LEGACY_FILE_NAME, FILE_NAME);
                }
                p.setProperty(KEY, value);
                writeKey(file, existed, value);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/write {}; aether_certus stays enabled", FILE_NAME, e);
            p = new Properties();
        }
        props = p;
        return p;
    }

    /** Reads the old Dunes-file switch. Never creates the Dunes file; any problem counts as "not off". */
    private static boolean legacySwitchIsOff(Path legacyFile) {
        try {
            if (!Files.exists(legacyFile)) {
                return false;
            }
            Properties legacy = new Properties();
            try (InputStream in = Files.newInputStream(legacyFile)) {
                legacy.load(in);
            }
            String v = legacy.getProperty(LEGACY_KEY);
            return v != null && v.trim().equalsIgnoreCase("false");
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read {} for the old aether_certus switch; ignoring it", LEGACY_FILE_NAME, e);
            return false;
        }
    }

    /** Appends the key with a comment. Existing lines are never rewritten. A failed write is logged and ignored. */
    private static void writeKey(Path file, boolean existed, String value) {
        StringBuilder text = new StringBuilder();
        try {
            if (existed && needsLeadingNewline(file)) {
                text.append('\n');
            }
            if (!existed) {
                text.append("# Building Bridges: Applied Energistics 2 x Aether certus ore compat.\n");
            }
            text.append("# Master switch for the holystone certus quartz ores (worldgen, loot, creative tab and JEI entries). ")
                    .append("false turns the whole module off.\n")
                    .append(KEY).append('=').append(value).append('\n');
            Files.writeString(file, text.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not write {}; using the in-memory default", FILE_NAME, e);
        }
    }

    /** True when the existing file does not end with a line break, so appended text would join its last line. */
    private static boolean needsLeadingNewline(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return bytes.length > 0 && bytes[bytes.length - 1] != '\n';
    }
}
