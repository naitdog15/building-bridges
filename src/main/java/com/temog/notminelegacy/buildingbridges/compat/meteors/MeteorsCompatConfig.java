package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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
                "Master switch for the whole AE2 x Oh My Meteors compat (packs, Java hooks, meteor rites and the meteor ward). false turns it all off."));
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
                "The compat expects Applied Energistics 2 15.4.x and Oh My Meteors 1.5.x or 1.6.x. For now a different version only logs "
                        + "a warning; this key is reserved for a stricter mode later. true silences the warning."));
        KEYS.put("endGuardEnabled", new Key("true",
                "Cancel Oh My Meteors meteors that try to spawn in the End."));
        KEYS.put("blockPlaneSkyDust", new Key("true",
                "Stop the AE2 Annihilation Plane from generating sky dust by itself at build height, "
                        + "so sky dust stays tied to meteor impacts."));

        // ---- Meteor rites (Remnant Stars rituals that call a meteor down) ----
        KEYS.put("meteorRites.enabled", new Key("true",
                "Master switch for the Remnant Stars meteor rites. false = the rites refuse to start (no offerings are taken)."));
        KEYS.put("meteorRites.size", new Key("8",
                "Size of the meteor a rite calls down (1 to 16). Oh No, More Meteors! variants apply their own size multipliers on top."));
        KEYS.put("meteorRites.delayTicks", new Key("60",
                "Ticks between the answer-star being caught or fading and the meteor spawning (0 to 1200, 20 ticks = 1 second)."));
        KEYS.put("meteorRites.height", new Key("60",
                "How many blocks above the landing point the meteor spawns (16 to 256). It falls straight down onto the point."));

        // ---- Meteor ward (Remnant Stars Sky Ward ritual: meteors that would land in the ward are turned into a tribute chest) ----
        KEYS.put("meteorWard.enabled", new Key("true",
                "Master switch for the Sky Ward meteor hooks. false = meteors are never vetoed by a Remnant Stars Sky Ward (the ritual itself stays in Remnant Stars)."));
        KEYS.put("meteorWard.chestYieldPercent", new Key("50",
                "Percent (0 to 100) of a blocked meteor's yield that is put into the tribute chest. 0 = an empty chest."));
        KEYS.put("meteorWard.sweepTicks", new Key("20",
                "Ticks between sweeps of the meteors already in flight for ones heading into a ward (1 to 200, 20 ticks = 1 second)."));

        // ---- AE2 meteor variant (small procedural AE2-style landing site on a share of Oh My Meteors) ----
        KEYS.put("ae2VariantEnabled", new Key("true",
                "Master switch for the AE2 meteor variant (roll, landing hook, trail). "
                        + "false = every meteor behaves like plain Oh My Meteors."));
        KEYS.put("ae2VariantChancePercent", new Key("12.0",
                "Percent of eligible falling meteors that become Sky Stone (AE2) meteors (0 to 100). 0 disables rolling. "
                        + "Oh No, More Meteors! rolls its own variants first, so the effective share is a little lower."));
        KEYS.put("ae2VariantAllowedDimensions", new Key("minecraft:overworld",
                "Comma-separated dimension ids (the level key, not the dimension type) where meteors may become AE2 meteors."));
        KEYS.put("ae2VariantMinSize", new Key("2",
                "Smallest Oh My Meteors size that can roll (1 to 50). Size 1 is a single block, too small for a site."));
        KEYS.put("ae2VariantMaxSize", new Key("20",
                "Largest Oh My Meteors size that can roll (1 to 50); also the size at which the site reaches its maximum radius. "
                        + "Bigger meteors never roll."));
        KEYS.put("ae2VariantMinRadius", new Key("2.7",
                "Sky stone body radius at the smallest size (2.65 to 8). Below 2.65 the cube room is not sealed."));
        KEYS.put("ae2VariantMaxRadius", new Key("4.5",
                "Sky stone body radius at ae2VariantMaxSize (2.65 to 8). AE2 itself uses 2 to 8."));
        KEYS.put("ae2VariantCraterCurve", new Key("0.10",
                "Bowl steepness (0.02 to 0.5): a cell is carved when its height is above the floor plus distance squared times this. "
                        + "AE2 uses 0.02 for its huge craters; larger means a smaller bowl."));
        KEYS.put("ae2VariantFalloutOffset", new Key("1.5",
                "Rubble ring scale (0 to 8): the rubble shell uses (2 * radius + this) squared. AE2 uses 5."));
        KEYS.put("ae2VariantFalloutChancePercent", new Key("25.0",
                "Chance in percent that a candidate cell in the rubble shell gets a block (0 to 100). AE2 uses 40."));
        KEYS.put("ae2VariantPitChancePercent", new Key("35.0",
                "Chance in percent that an exposed surface block near the bowl is pitted (0 to 100). AE2 uses 60."));
        KEYS.put("ae2VariantPureCraterChancePercent", new Key("10.0",
                "Chance in percent of a pure bowl with no slumping and no rubble (0 to 100), as in AE2."));
        KEYS.put("ae2VariantCraterWeights", new Key("normal:80,obsidian:20",
                "Weighted crater fill as name:weight pairs. Names: normal, obsidian, lava, water, snow, ice, none. "
                        + "Obsidian, snow and ice line the bowl; lava and water make a shallow pool that can spill on uneven ground. "
                        + "Without biome awareness only normal and obsidian look right everywhere; none buries the whole egg."));
        KEYS.put("ae2VariantCubeChancePercent", new Key("100.0",
                "Chance in percent that the site contains the mysterious cube (0 to 100). The cube is the only press source."));
        KEYS.put("ae2VariantCertusFloor", new Key("true",
                "Certus floor with AE2's five-way budding mix and 70% buds in the sealed room. false = plain sky stone floor."));
        KEYS.put("ae2VariantBlastPower", new Key("3.0",
                "Explosion strength used for the AE2 meteor's blast (0 to 20). 0 = keep Oh My Meteors' full blast for its size. "
                        + "Oh My Meteors' own explosion modifier and multiplier still apply on top."));
        KEYS.put("ae2VariantMaxChanges", new Key("6000",
                "Cap on total block writes per site (500 to 50000). The bowl and the core (egg, room, cube) are always written in full, "
                        + "so they can exceed it; rubble, slumping and pitting stop as soon as the writes so far reach the cap."));
        KEYS.put("ae2VariantRequireMeteorGriefing", new Key("false",
                "true = no AE2 site when Oh My Meteors meteor_griefing is false. "
                        + "Oh My Meteors itself still places structures with griefing off, so false matches it."));
        KEYS.put("ae2VariantTrailEnabled", new Key("true",
                "Violet and blue server-side particle wake on AE2 meteors while they fall."));
        KEYS.put("ae2VariantTrailIntervalTicks", new Key("2",
                "Ticks between trail emissions (1 to 10); particle counts scale with it."));
        KEYS.put("ae2VariantImpactFxEnabled", new Key("true",
                "Mineral particle burst and crystal sound at the impact."));
        KEYS.put("ae2VariantSizeMult", new Key("1.15",
                "Size multiplier applied once to a Sky Stone meteor when it is claimed (0.25 to 4.0), like the Oh No, More Meteors! variants."));
        KEYS.put("ae2VariantSpeedMult", new Key("0.8",
                "Fall speed multiplier of a Sky Stone meteor (0.25 to 4.0). Multiplies how much speed it gains every tick."));
        KEYS.put("skyStoneTrickleChancePercent", new Key("8",
                "Percent of stone, cobblestone, coal ore, tuff and granite-type blocks in a PLAIN Oh My Meteors crater that turn into "
                        + "sky stone (0 to 100). 0 turns the trickle off. Variant craters of Oh No, More Meteors! use their own chance."));
        KEYS.put("configRevision", new Key("2",
                "Internal marker, do not edit. Revision 2 raised ae2VariantChancePercent from the old default 5.0 to 12.0 (once)."));
    }

    /** Keys that already logged a bad-value warning, so a per-meteor accessor cannot spam the log. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    /** Valid crater fill names, in AE2 order. Kept as plain strings so this class needs no WP3 type. */
    private static final List<String> CRATER_NAMES =
            List.of("none", "normal", "lava", "obsidian", "water", "snow", "ice");

    private static Properties props;

    private MeteorsCompatConfig() {}

    /**
     * Drops the cached properties so the next read reloads the file. Called by the config UI after it rewrites
     * the file; the next read re-runs the one-time upgrade and backfill, which are no-ops on a current file.
     */
    public static synchronized void invalidate() {
        props = null;
    }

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
        return flag("enabled") && flag("endGuardEnabled");
    }

    // ---- Meteor rites ----

    public static boolean meteorRitesEnabled() {
        return flag("enabled") && flag("meteorRites.enabled");
    }

    public static int meteorRitesSize() {
        return integer("meteorRites.size", 8, 1, 16);
    }

    public static int meteorRitesDelayTicks() {
        return integer("meteorRites.delayTicks", 60, 0, 1200);
    }

    public static int meteorRitesHeight() {
        return integer("meteorRites.height", 60, 16, 256);
    }

    public static boolean meteorWardEnabled() {
        return flag("enabled") && flag("meteorWard.enabled");
    }

    /** Percent of the yield that goes into the chest, clamped to 0 to 100. */
    public static int meteorWardChestYieldPercent() {
        return integer("meteorWard.chestYieldPercent", 50, 0, 100);
    }

    public static int meteorWardSweepTicks() {
        return integer("meteorWard.sweepTicks", 20, 1, 200);
    }

    /** Stop the Annihilation Plane from making sky dust. */
    public static boolean blockPlaneSkyDust() {
        return flag("enabled") && flag("blockPlaneSkyDust");
    }

    // ------------------------------------------------------------------ AE2 meteor variant

    /** Master switch for the AE2 meteor variant. Default true. */
    public static boolean ae2VariantEnabled() {
        return flag("enabled") && flag("ae2VariantEnabled");
    }

    /** Percent of eligible meteors that roll as AE2 meteors. Default 12.0, range 0..100. */
    public static double ae2VariantChancePercent() {
        return number("ae2VariantChancePercent", 12.0, 0.0, 100.0);
    }

    /** Size multiplier applied once at claim. Default 1.15, range 0.25..4.0. */
    public static double ae2VariantSizeMult() {
        return number("ae2VariantSizeMult", 1.15, 0.25, 4.0);
    }

    /** Fall speed multiplier on OMM's acceleration. Default 0.8, range 0.25..4.0. */
    public static double ae2VariantSpeedMult() {
        return number("ae2VariantSpeedMult", 0.8, 0.25, 4.0);
    }

    /** Percent of target blocks in a plain OMM crater swapped for sky stone. Default 8, range 0..100. */
    public static double skyStoneTrickleChancePercent() {
        return number("skyStoneTrickleChancePercent", 8.0, 0.0, 100.0);
    }

    /**
     * Dimension ids (level keys) where meteors may roll. Invalid entries are dropped with one warning.
     * An empty set means "nothing allowed". A missing or unreadable key gives the Overworld.
     */
    public static Set<ResourceLocation> ae2VariantAllowedDimensions() {
        String raw = text("ae2VariantAllowedDimensions", "minecraft:overworld");
        Set<ResourceLocation> out = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            ResourceLocation id = ResourceLocation.tryParse(t);
            if (id == null) {
                warnOnce("ae2VariantAllowedDimensions:" + t,
                        "invalid dimension id '{}' in ae2VariantAllowedDimensions, ignoring it", t);
                continue;
            }
            out.add(id);
        }
        return Collections.unmodifiableSet(out);
    }

    /** Smallest size that can roll. Default 2, range 1..50. */
    public static int ae2VariantMinSize() {
        return integer("ae2VariantMinSize", 2, 1, 50);
    }

    /** Largest size that can roll. Default 20, range 1..50, never below the minimum size. */
    public static int ae2VariantMaxSize() {
        return Math.max(ae2VariantMinSize(), integer("ae2VariantMaxSize", 20, 1, 50));
    }

    /** Body radius at the smallest size. Default 2.7, range 2.65..8. */
    public static double ae2VariantMinRadius() {
        return number("ae2VariantMinRadius", 2.7, 2.65, 8.0);
    }

    /** Body radius at the largest size. Default 4.5, range 2.65..8, never below the minimum radius. */
    public static double ae2VariantMaxRadius() {
        return Math.max(ae2VariantMinRadius(), number("ae2VariantMaxRadius", 4.5, 2.65, 8.0));
    }

    /** Bowl steepness. Default 0.10, range 0.02..0.5. */
    public static double ae2VariantCraterCurve() {
        return number("ae2VariantCraterCurve", 0.10, 0.02, 0.5);
    }

    /** Rubble ring scale. Default 1.5, range 0..8. */
    public static double ae2VariantFalloutOffset() {
        return number("ae2VariantFalloutOffset", 1.5, 0.0, 8.0);
    }

    /** Percent chance a rubble candidate gets a block. Default 25.0, range 0..100. */
    public static double ae2VariantFalloutChancePercent() {
        return number("ae2VariantFalloutChancePercent", 25.0, 0.0, 100.0);
    }

    /** Percent chance an exposed surface block near the bowl is pitted. Default 35.0, range 0..100. */
    public static double ae2VariantPitChancePercent() {
        return number("ae2VariantPitChancePercent", 35.0, 0.0, 100.0);
    }

    /** Percent chance of a pure bowl (no slumping, no rubble). Default 10.0, range 0..100. */
    public static double ae2VariantPureCraterChancePercent() {
        return number("ae2VariantPureCraterChancePercent", 10.0, 0.0, 100.0);
    }

    /**
     * Crater fill weights as lower-case name to weight (&gt;= 0). Unknown names and bad weights are dropped with one
     * warning. If nothing usable is left, or every weight is zero, the answer is {normal=80, obsidian=20}.
     */
    public static Map<String, Integer> ae2VariantCraterWeights() {
        String raw = text("ae2VariantCraterWeights", "normal:80,obsidian:20");
        Map<String, Integer> out = new LinkedHashMap<>();
        int total = 0;
        for (String part : raw.split(",")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            int colon = t.indexOf(':');
            String name = (colon < 0 ? t : t.substring(0, colon)).trim().toLowerCase(Locale.ROOT);
            if (!CRATER_NAMES.contains(name)) {
                warnOnce("ae2VariantCraterWeights:" + name,
                        "unknown crater name '{}' in ae2VariantCraterWeights, ignoring it", name);
                continue;
            }
            int weight;
            if (colon < 0) {
                weight = 1;
            } else {
                try {
                    weight = Integer.parseInt(t.substring(colon + 1).trim());
                } catch (NumberFormatException e) {
                    warnOnce("ae2VariantCraterWeights:" + t,
                            "bad weight in '{}' in ae2VariantCraterWeights, ignoring that entry", t);
                    continue;
                }
            }
            if (weight < 0) {
                weight = 0;
            }
            out.merge(name, weight, Integer::sum);
        }
        for (int w : out.values()) {
            total += w;
        }
        if (total <= 0) {
            Map<String, Integer> def = new LinkedHashMap<>();
            def.put("normal", 80);
            def.put("obsidian", 20);
            return Collections.unmodifiableMap(def);
        }
        return Collections.unmodifiableMap(out);
    }

    /** Percent chance the site holds the mysterious cube. Default 100.0, range 0..100. */
    public static double ae2VariantCubeChancePercent() {
        return number("ae2VariantCubeChancePercent", 100.0, 0.0, 100.0);
    }

    /** Certus floor with budding blocks and buds. Default true. */
    public static boolean ae2VariantCertusFloor() {
        return flag("ae2VariantCertusFloor");
    }

    /** Blast strength of the AE2 meteor. Default 3.0, range 0..20. 0 keeps Oh My Meteors' full blast. */
    public static double ae2VariantBlastPower() {
        return number("ae2VariantBlastPower", 3.0, 0.0, 20.0);
    }

    /** Hard cap on block writes per site. Default 6000, range 500..50000. */
    public static int ae2VariantMaxChanges() {
        return integer("ae2VariantMaxChanges", 6000, 500, 50000);
    }

    /** True = no site when Oh My Meteors meteor_griefing is false. Default false. */
    public static boolean ae2VariantRequireMeteorGriefing() {
        return flag("ae2VariantRequireMeteorGriefing");
    }

    /** Violet/blue particle wake while falling. Default true. */
    public static boolean ae2VariantTrailEnabled() {
        return flag("ae2VariantTrailEnabled");
    }

    /** Ticks between trail emissions. Default 2, range 1..10. */
    public static int ae2VariantTrailIntervalTicks() {
        return integer("ae2VariantTrailIntervalTicks", 2, 1, 10);
    }

    /** Mineral particle burst and crystal sound at impact. Default true. */
    public static boolean ae2VariantImpactFxEnabled() {
        return flag("ae2VariantImpactFxEnabled");
    }

    // ------------------------------------------------------------------ typed readers

    /** Reads a decimal number, clamped to [min, max]. Bad text or a read failure gives the default (one warning). */
    private static double number(String key, double def, double min, double max) {
        try {
            String v = load().getProperty(key);
            if (v == null) {
                return def;
            }
            double d = Double.parseDouble(v.trim());
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                throw new NumberFormatException("not finite");
            }
            return Math.max(min, Math.min(max, d));
        } catch (NumberFormatException e) {
            warnOnce(key, "invalid value for {} (not a number), leaving {}", key, def);
            return def;
        } catch (RuntimeException e) {
            warnOnce(key, "Meteors compat config check failed for '{}', leaving {}", key, def);
            return def;
        }
    }

    /** Reads a whole number, clamped to [min, max]. Bad text or a read failure gives the default (one warning). */
    private static int integer(String key, int def, int min, int max) {
        try {
            String v = load().getProperty(key);
            if (v == null) {
                return def;
            }
            int i = Integer.parseInt(v.trim());
            return Math.max(min, Math.min(max, i));
        } catch (NumberFormatException e) {
            warnOnce(key, "invalid value for {} (not a whole number), leaving {}", key, def);
            return def;
        } catch (RuntimeException e) {
            warnOnce(key, "Meteors compat config check failed for '{}', leaving {}", key, def);
            return def;
        }
    }

    /** Reads raw text (trimmed). A missing key or a read failure gives the default. */
    private static String text(String key, String def) {
        try {
            String v = load().getProperty(key);
            return v == null ? def : v.trim();
        } catch (RuntimeException e) {
            warnOnce(key, "Meteors compat config check failed for '{}', leaving {}", key, def);
            return def;
        }
    }

    private static void warnOnce(String token, String message, Object... args) {
        if (WARNED.add(token)) {
            LOGGER.warn("[BuildingBridges] " + message, args);
        }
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
                upgradeChanceDefault(file, p);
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
     * One-time upgrade for files written before configRevision existed: a saved ae2VariantChancePercent of exactly 5.0
     * (the old default) becomes 12.0, in memory and in the file line. Any other value is the player's choice and stays.
     * The configRevision marker is added afterwards by {@link #backfill}, so this never runs twice.
     */
    private static void upgradeChanceDefault(Path file, Properties loaded) {
        try {
            if (loaded.getProperty("configRevision") != null) {
                return;
            }
            String v = loaded.getProperty("ae2VariantChancePercent");
            if (v == null) {
                return;
            }
            double d;
            try {
                d = Double.parseDouble(v.trim());
            } catch (NumberFormatException e) {
                return;
            }
            if (d != 5.0) {
                return;
            }
            loaded.setProperty("ae2VariantChancePercent", "12.0");
            String text = Files.readString(file, StandardCharsets.UTF_8);
            String changed = text.replaceFirst("(?m)^(\\s*ae2VariantChancePercent\\s*[=:]\\s*)[^\\r\\n]*", "$1" + "12.0");
            if (!changed.equals(text)) {
                Files.writeString(file, changed, StandardCharsets.UTF_8);
            }
            LOGGER.info("[BuildingBridges] ae2VariantChancePercent was the old default 5.0; raised to 12.0 (one-time upgrade)");
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not apply the one-time ae2VariantChancePercent upgrade to {}", FILE_NAME, e);
        }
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
