package com.temog.notminelegacy.buildingbridges.compat.trims;

import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Properties toggles for the armor-trim bridge ({@code config/buildingbridges-armor-trims.properties}).
 * Same shape as {@code DunesCompatConfig} (independent of the BB ForgeConfigSpec, which cannot gate
 * packs because it loads after AddPackFindersEvent), except that each key has its own default:
 * every key defaults to true ({@code ru_prismarite} was off until 2026-11-13; turned on per the modded-armour audit I5).
 * A missing or invalid value falls back to that key's default. Unknown keys are ignored, so an old file
 * that still has {@code electrum_item_icons.enabled} (pack removed 2026-11-12) loads fine.
 */
public final class TrimBridgeConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(TrimBridgeConfig.class);
    private static final String FILE_NAME = "buildingbridges-armor-trims.properties";

    /** Cross-mod palette merge mixin (moved from Remnant Stars). */
    public static final String PALETTE_MERGE = "palette_merge";
    /** Per-pattern trim icon sprites for the trim icon reader (Overdue Overhauls / NML), moved from Remnant Stars. */
    public static final String PATTERN_ICONS = "pattern_icons";
    /** F7a: missing Deep Aether stormforged trim material name. */
    public static final String DEEP_AETHER_LANG = "deep_aether_lang";
    /** F7b: Nekoma's Fixed jewel template in minecraft:trim_templates. */
    public static final String NF_TEMPLATE_TAG = "nf_template_tag";
    /** F4: drop Regions Unexplored prismarite_cluster from minecraft:trim_materials (no material JSON). */
    public static final String RU_PRISMARITE = "ru_prismarite";
    /** Trim palette audit log line per trim atlas load. */
    public static final String AUDIT_LOG = "audit_log";
    /** Deep Aether skyjade/stratus darker palettes on their own armour, registered through Blueprint. */
    public static final String DEEP_AETHER_DARKER = "deep_aether_darker";
    /** Aether glove item icons: draw the trim from the material's own sprite instead of vanilla trim_type indices. */
    public static final String GLOVE_ICONS = "glove_icons";
    /** Aether valkyrie armour + gloves (and sentry boots) in minecraft:trimmable_armor. */
    public static final String AETHER_TRIMMABLE = "aether_trimmable";

    private static final Map<String, Boolean> DEFAULTS = new LinkedHashMap<>();
    static {
        DEFAULTS.put(PALETTE_MERGE, true);
        DEFAULTS.put(PATTERN_ICONS, true);
        DEFAULTS.put(DEEP_AETHER_LANG, true);
        DEFAULTS.put(NF_TEMPLATE_TAG, true);
        DEFAULTS.put(RU_PRISMARITE, true);
        DEFAULTS.put(AUDIT_LOG, true);
        DEFAULTS.put(DEEP_AETHER_DARKER, true);
        DEFAULTS.put(GLOVE_ICONS, true);
        DEFAULTS.put(AETHER_TRIMMABLE, true);
    }

    private static Properties props;

    private TrimBridgeConfig() {}

    public static boolean isEnabled(String id) {
        boolean def = DEFAULTS.getOrDefault(id, true);
        try {
            Properties p = load();
            String m = p.getProperty("enabled");
            if (m != null && m.trim().equalsIgnoreCase("false")) {
                return false;
            }
            String v = p.getProperty(id + ".enabled");
            if (v == null) {
                return def;
            }
            String t = v.trim();
            if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) {
                LOGGER.warn("[BuildingBridges] invalid value '{}' for {}.enabled, using default {}", v, id, def);
                return def;
            }
            return Boolean.parseBoolean(t);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Armor-trim config check failed for '{}', using default {}", id, def, e);
            return def;
        }
    }

    /** True unless the top-level {@code enabled} key is false. Fail-open. */
    public static boolean masterEnabled() {
        try {
            String m = load().getProperty("enabled");
            return m == null || !m.trim().equalsIgnoreCase("false");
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
                for (Map.Entry<String, Boolean> e : DEFAULTS.entrySet()) {
                    p.setProperty(e.getKey() + ".enabled", Boolean.toString(e.getValue()));
                }
                try (OutputStream out = Files.newOutputStream(file)) {
                    p.store(out, "Building Bridges: cross-mod armor trims. Set <id>.enabled=false/true. "
                            + "Every key is on by default.");
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/write {}; armor-trim bridge uses defaults", FILE_NAME, e);
            p = new Properties();
        }
        props = p;
        return p;
    }
}
