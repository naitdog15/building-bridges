package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Properties kill-switch for the AE2 x Oh My Meteors compat module. Deliberately independent of
 * the Building Bridges COMMON ForgeConfigSpec. Fail-open: any problem leaves the defaults.
 *
 * Every known key is written to the file with a '#' comment line the first time it is missing, so an
 * older file gains new keys without losing the player's existing values (existing lines are never rewritten).
 */
public final class MeteorsCompatConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsCompatConfig.class);
    private static final String FILE_NAME = "buildingbridges-meteors-compat.properties";

    /** One known key: its default and the comment written above it. */
    private record Key(String defaultValue, String comment) {}

    /** All known keys in file order. Defaults are what a missing or unreadable file means. */
    private static final Map<String, Key> KEYS = new LinkedHashMap<>();

    static {
        KEYS.put("enabled", new Key("true",
                "Master switch for the whole AE2 x Oh My Meteors compat (packs and Java hooks). false turns it all off."));
        KEYS.put("stripFluixResearcherTrades", new Key("true",
                "Master switch for removing the Fluix Researcher's sky stone, press and meteorite compass trades, "
                        + "so those items only come from Oh My Meteors impacts. false keeps every Fluix Researcher trade; "
                        + "the three switches below only matter while this is true."));
        KEYS.put("stripSkyStoneTrade", new Key("true",
                "Remove the Fluix Researcher's sky stone block trade (needs stripFluixResearcherTrades=true)."));
        KEYS.put("stripPressTrades", new Key("true",
                "Remove the Fluix Researcher's four processor press trades: calculation, engineering, logic and silicon "
                        + "(needs stripFluixResearcherTrades=true)."));
        KEYS.put("stripCompassTrade", new Key("true",
                "Remove the Fluix Researcher's meteorite compass trade (needs stripFluixResearcherTrades=true). "
                        + "The compass crafting recipe stays disabled by the compat data pack either way."));
        KEYS.put("cleanExistingVillagers", new Key("true",
                "Also remove the stripped trades from Fluix Researchers that already exist in a world "
                        + "(for example old villagers or cured zombie villagers). false only affects newly generated trades."));
        KEYS.put("ignoreVersionPin", new Key("false",
                "The compat expects Applied Energistics 2 15.4.x and Oh My Meteors 1.5.0. For now a different version only logs "
                        + "a warning; this key is reserved for a stricter mode later. true silences the warning."));
        KEYS.put("endGuardEnabled", new Key("true",
                "Cancel Oh My Meteors meteors that try to spawn in the End."));
        KEYS.put("blockPlaneSkyDust", new Key("true",
                "Stop the AE2 Annihilation Plane from generating sky dust by itself at build height, "
                        + "so sky dust stays tied to meteor impacts."));
    }

    private static Properties props;

    private MeteorsCompatConfig() {}

    /** Master switch for the whole module (packs and Java hooks). */
    public static boolean isEnabled() {
        return flag("enabled");
    }

    /** Master switch for stripping the Fluix Researcher's trades (consumed by the trade event). */
    public static boolean stripFluixResearcherTrades() {
        return flag("stripFluixResearcherTrades");
    }

    /** Strip the sky stone block trade. Only meaningful while the master switch is true. */
    public static boolean stripSkyStoneTrade() {
        return flag("stripSkyStoneTrade");
    }

    /** Strip the four processor press trades. Only meaningful while the master switch is true. */
    public static boolean stripPressTrades() {
        return flag("stripPressTrades");
    }

    /** Strip the meteorite compass trade. Only meaningful while the master switch is true. */
    public static boolean stripCompassTrade() {
        return flag("stripCompassTrade");
    }

    /** Also clean the offers of Fluix Researchers that already exist. */
    public static boolean cleanExistingVillagers() {
        return flag("cleanExistingVillagers");
    }

    /** True silences the version pin warning. Default false. */
    public static boolean ignoreVersionPin() {
        return flag("ignoreVersionPin");
    }

    /** Cancel OMM meteors in the End. */
    public static boolean endGuardEnabled() {
        return flag("endGuardEnabled");
    }

    /** Stop the Annihilation Plane from making sky dust. */
    public static boolean blockPlaneSkyDust() {
        return flag("blockPlaneSkyDust");
    }

    private static boolean flag(String key) {
        boolean def = defaultOf(key);
        try {
            String v = load().getProperty(key);
            if (v == null) {
                return def;
            }
            String t = v.trim();
            if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) {
                LOGGER.warn("[BuildingBridges] invalid value '{}' for {}, leaving {}", v, key, def);
                return def;
            }
            return Boolean.parseBoolean(t);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat config check failed for '{}', leaving {}", key, def, e);
            return def;
        }
    }

    private static boolean defaultOf(String key) {
        Key k = KEYS.get(key);
        return k != null && Boolean.parseBoolean(k.defaultValue());
    }

    private static synchronized Properties load() {
        if (props != null) {
            return props;
        }
        Properties p = new Properties();
        try {
            Path file = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
            boolean existed = Files.exists(file);
            if (existed) {
                try (InputStream in = Files.newInputStream(file)) {
                    p.load(in);
                }
            }
            backfill(file, p, existed);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not read/write {}; Meteors compat keeps its defaults", FILE_NAME, e);
            p = new Properties();
        }
        props = p;
        return p;
    }

    /**
     * Appends every known key that is missing from the file, each with a '#' comment line. Existing lines are
     * never changed. A failed write is logged and ignored; the in-memory defaults still apply.
     */
    private static void backfill(Path file, Properties loaded, boolean existed) {
        StringBuilder add = new StringBuilder();
        if (!existed) {
            add.append("# Building Bridges: Applied Energistics 2 x Oh My Meteors compat.\n")
                    .append("# Set enabled=false to disable it. Missing keys are added automatically with their defaults.\n");
        }
        int added = 0;
        for (Map.Entry<String, Key> e : KEYS.entrySet()) {
            if (loaded.getProperty(e.getKey()) != null) {
                continue;
            }
            add.append('\n')
                    .append("# ").append(e.getValue().comment()).append('\n')
                    .append(e.getKey()).append('=').append(e.getValue().defaultValue()).append('\n');
            added++;
        }
        if (added == 0 && existed) {
            return;
        }
        try {
            String text = add.toString();
            if (existed && needsLeadingNewline(file)) {
                text = "\n" + text;
            }
            Files.writeString(file, text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            if (added > 0 && existed) {
                LOGGER.info("[BuildingBridges] Added {} missing key(s) to {}", added, FILE_NAME);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not add missing keys to {}; using defaults for them", FILE_NAME, e);
        }
    }

    /** True when the existing file does not end with a line break, so appended text would join its last line. */
    private static boolean needsLeadingNewline(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        return bytes.length > 0 && bytes[bytes.length - 1] != '\n';
    }
}
