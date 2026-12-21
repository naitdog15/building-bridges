package com.temog.notminelegacy.buildingbridges.compat.dunes;

import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Keys for the dunes_spawner_remap processor, kept in the existing
 * {@code buildingbridges-dunes-compat.properties}. Missing keys are appended once per boot
 * (DunesCompatConfig is not touched). Fail-open: bad values fall back to defaults with a WARN.
 */
public final class DunesRemapConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(DunesRemapConfig.class);
    private static final String FILE_NAME = "buildingbridges-dunes-compat.properties";

    private static final String[][] DEFAULTS = {
            {"spawner_remap.enabled", "true"},
            {"spawns.enabled", "true"},
            {"parched.candidates", "reinandruin:parched,mountsofmayhem:parched,minecraft:parched"},
            {"sulfur_cube.weight", "8"},
            {"sulfur_cube.biomes", ""},
            {"mummy.id", "thedunes:mummy"},
            {"mummy.share", "0.5"},
    };

    private static Properties props;

    private DunesRemapConfig() {}

    public static boolean enabled() {
        try {
            if (!DunesCompatConfig.masterOn(load())) return false;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] remap master read failed, leaving enabled", e);
        }
        String v = get("spawner_remap.enabled").trim();
        if (v.equalsIgnoreCase("true")) return true;
        if (v.equalsIgnoreCase("false")) return false;
        LOGGER.warn("[BuildingBridges] invalid spawner_remap.enabled '{}', leaving enabled", v);
        return true;
    }

    public static List<String> parchedCandidates() {
        return list(get("parched.candidates"));
    }

    /**
     * Sulfur cube share (percent, clamped 5..10; 0 disables) ADDED to mixed SpawnPotentials pools that contain
     * slime. Single-mob spawners (ntrials SpawnEntity) always convert slime to the cube regardless of this value.
     */
    public static int sulfurCubeWeight() {
        String v = get("sulfur_cube.weight").trim();
        try {
            int w = Integer.parseInt(v);
            if (w <= 0) return 0;
            return Math.max(5, Math.min(10, w));
        } catch (NumberFormatException e) {
            LOGGER.warn("[BuildingBridges] invalid sulfur_cube.weight '{}', using 8", v);
            return 8;
        }
    }

    public static List<String> sulfurCubeBiomes() {
        return list(get("sulfur_cube.biomes"));
    }

    public static String mummyId() {
        return get("mummy.id").trim();
    }

    public static float mummyShare() {
        String v = get("mummy.share").trim();
        try {
            float f = Float.parseFloat(v);
            return Math.max(0f, Math.min(1f, f));
        } catch (NumberFormatException e) {
            LOGGER.warn("[BuildingBridges] invalid mummy.share '{}', using 0.5", v);
            return 0.5f;
        }
    }

    private static List<String> list(String raw) {
        List<String> out = new ArrayList<>();
        for (String s : raw.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static String get(String key) {
        try {
            String v = load().getProperty(key);
            if (v != null) return v;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] remap config read failed for '{}', using default", key, e);
        }
        for (String[] d : DEFAULTS) {
            if (d[0].equals(key)) return d[1];
        }
        return "";
    }

    /** Drops the cached file so the next read sees an edit made by the config UI. */
    public static synchronized void invalidate() {
        props = null;
    }

    private static synchronized Properties load() {
        if (props != null) return props;
        Properties p = new Properties();
        try {
            Path file = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
            if (Files.exists(file)) {
                try (InputStream in = Files.newInputStream(file)) {
                    p.load(in);
                }
            }
            StringBuilder missing = new StringBuilder();
            for (String[] d : DEFAULTS) {
                if (p.getProperty(d[0]) == null) {
                    missing.append(d[0]).append('=').append(d[1]).append('\n');
                    p.setProperty(d[0], d[1]);
                }
            }
            if (missing.length() > 0) {
                String block = "\n# Building Bridges: Dunes spawner remap (dunes_spawner_remap)\n" + missing;
                Files.writeString(file, block, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/append {}; remap config uses defaults", FILE_NAME, e);
        }
        props = p;
        return p;
    }
}
