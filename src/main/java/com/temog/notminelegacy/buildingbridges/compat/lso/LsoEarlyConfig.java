package com.temog.notminelegacy.buildingbridges.compat.lso;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;

import net.minecraftforge.fml.loading.FMLPaths;

import org.slf4j.Logger;

import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Early reader for the four {@code [lsoconfig]} toggles in
 * {@code config/buildingbridges/legendarysurvivaloverhaul-advisories.toml}.
 *
 * <h2>Why this exists (do not "simplify" it away)</h2>
 * The mixins that consume these toggles ({@code LsoConfigPatchMixin}, and any future patch of
 * LSO's own {@code Config} declarations) fire while <em>LSO's</em> {@code Config} class is being
 * initialised — during LSO's mod construction. {@code mods.toml} orders BuildingBridges
 * <b>AFTER</b> LSO, so BuildingBridges' own Forge config is not loaded yet at that moment and
 * {@link net.minecraftforge.common.ForgeConfigSpec.ConfigValue#get()} throws
 * {@link IllegalStateException} until it is. Reading these through
 * {@link com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig} would therefore crash
 * startup, not merely misbehave.
 *
 * <p>So this class parses the very same file directly with NightConfig
 * ({@code com.electronwill.nightconfig}, which Forge already ships and uses for its own configs —
 * see {@link com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlConfig} for the
 * established house precedent). The keys stay declared in {@code LsoBridgeConfig} so the file is
 * still <em>generated</em> with proper comments and defaults; this is a second <b>reader</b> of one
 * file, never a second source of truth.
 *
 * <p><b>Consequence, by design:</b> on a first launch the file does not exist yet, so the hardcoded
 * defaults apply and an edited value only takes effect from the <em>next</em> launch. That matches
 * the bridge's existing "every key in this file is restart-only" rule.
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li><b>Never throws.</b> It runs before any of the bridge's own error handling exists, so a
 *       missing file, an unreadable file, a malformed file, a missing section or a wrong-typed key
 *       all degrade to the hardcoded default. At most one WARN is logged for the whole process.</li>
 *   <li><b>Imports no LSO type</b>, so it is safe to load unconditionally and can be referenced
 *       from anywhere, gated or not.</li>
 *   <li><b>Reads the file once</b> and caches the snapshot for the life of the JVM.</li>
 * </ul>
 */
public final class LsoEarlyConfig {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Mirrors the path BuildingBridges registers {@code LsoBridgeConfig.SPEC} under. */
    private static final String CONFIG_SUBDIR = "buildingbridges";
    private static final String CONFIG_FILE_NAME = "legendarysurvivaloverhaul-advisories.toml";

    /** Mirrors the section pushed by {@code LsoBridgeConfig}'s sixth block. */
    private static final String SECTION = "lsoconfig";

    /** Mirrors the {@code master} section pushed first by {@code LsoBridgeConfig}. */
    private static final String MASTER_SECTION = "master";
    private static final String KEY_MASTER_ENABLED = "enabled";
    /** The bridge's canonical id; the latch lets the settings screen show configured versus effective. */
    private static final String LATCH_ID = "legendary-survival-overhaul-advisories";
    private static final boolean DEFAULT_MASTER_ENABLED = true;

    private static final String KEY_FIX_IN_WATER_DISTANCE_KEY   = "fixInWaterDistanceKey";
    private static final String KEY_OVERRIDE_PERFORMANCE_DEFAULTS = "overridePerformanceDefaults";
    private static final String KEY_FIX_INVALID_LIST_DEFAULTS   = "fixInvalidListDefaults";
    private static final String KEY_RELAX_IDENTIFIER_VALIDATORS = "relaxIdentifierValidators";

    /**
     * Hardcoded defaults. These MUST stay identical to the {@code define(...)} defaults in
     * {@code LsoBridgeConfig}'s {@code lsoconfig} section — they are what applies on a first launch
     * (no file yet) and on any read failure.
     */
    private static final boolean DEFAULT_FIX_IN_WATER_DISTANCE_KEY = true;
    private static final boolean DEFAULT_OVERRIDE_PERFORMANCE_DEFAULTS = true;
    private static final boolean DEFAULT_FIX_INVALID_LIST_DEFAULTS = true;
    private static final boolean DEFAULT_RELAX_IDENTIFIER_VALIDATORS = true;

    private static final Snapshot DEFAULTS = new Snapshot(
            DEFAULT_FIX_IN_WATER_DISTANCE_KEY,
            DEFAULT_OVERRIDE_PERFORMANCE_DEFAULTS,
            DEFAULT_FIX_INVALID_LIST_DEFAULTS,
            DEFAULT_RELAX_IDENTIFIER_VALIDATORS,
            DEFAULT_MASTER_ENABLED);

    private static final Object LOCK = new Object();
    private static volatile Snapshot cached;

    private LsoEarlyConfig() {}

    /**
     * Item 2 — rename LSO's duplicated {@code "Temperature Influence Outside Distance Multiplier"}
     * key on the in-water field so the in-water multiplier is reachable at all.
     */
    public static boolean fixInWaterDistanceKey() {
        return snapshot().fixInWaterDistanceKey;
    }

    /**
     * Item 4 — replace four of LSO's shipped {@code defineInRange} defaults with cheaper values.
     * Affects newly generated LSO configs only; an existing file keeps its own values.
     */
    public static boolean overridePerformanceDefaults() {
        return snapshot().overridePerformanceDefaults;
    }

    /**
     * Item 1a — strip optional-mod ids out of three of LSO's shipped list defaults, which can
     * otherwise never pass LSO's own registry-presence validator and drive a config rewrite loop.
     */
    public static boolean fixInvalidListDefaults() {
        return snapshot().fixInvalidListDefaults;
    }

    /**
     * Item 1b — loosen LSO's {@code validateEntityType} / {@code validateEffectName} from
     * registry-presence to syntax-only, covering hand-typed ids for absent mods too.
     */
    public static boolean relaxIdentifierValidators() {
        return snapshot().relaxIdentifierValidators;
    }

    // ------------------------------------------------------------------------------------------

    private static Snapshot snapshot() {
        Snapshot local = cached;
        if (local != null) {
            return local;
        }
        synchronized (LOCK) {
            local = cached;
            if (local == null) {
                local = load();
                cached = local;
                recordLatch(local.masterEnabled);
            }
            return local;
        }
    }

    /** Never throws — every failure path returns {@link #DEFAULTS} after at most one WARN. */
    private static Snapshot load() {
        Path file;
        try {
            file = resolveConfigFile();
        } catch (Throwable t) {
            warnOnce("could not resolve the config directory", null, t);
            return DEFAULTS;
        }

        try {
            if (file == null || Files.notExists(file)) {
                // Entirely normal on a first launch: Forge has not generated the file yet. No WARN
                // — the defaults ARE the intended behaviour here, nothing has gone wrong.
                return DEFAULTS;
            }

            CommentedConfig root;
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                root = new TomlParser().parse(reader);
            }

            // Bridge master: off forces all four repairs off (LSO's own declarations stay untouched).
            boolean master = DEFAULT_MASTER_ENABLED;
            Object rawMaster = root.get(MASTER_SECTION);
            if (rawMaster instanceof UnmodifiableConfig masterSection) {
                master = booleanValue(masterSection, KEY_MASTER_ENABLED, DEFAULT_MASTER_ENABLED);
            }

            Object rawSection = root.get(SECTION);
            if (!(rawSection instanceof UnmodifiableConfig section)) {
                // Pre-existing file written before this section was added. Defaults are correct.
                return master ? DEFAULTS : allOff();
            }

            return new Snapshot(
                    master && booleanValue(section, KEY_FIX_IN_WATER_DISTANCE_KEY, DEFAULT_FIX_IN_WATER_DISTANCE_KEY),
                    master && booleanValue(section, KEY_OVERRIDE_PERFORMANCE_DEFAULTS, DEFAULT_OVERRIDE_PERFORMANCE_DEFAULTS),
                    master && booleanValue(section, KEY_FIX_INVALID_LIST_DEFAULTS, DEFAULT_FIX_INVALID_LIST_DEFAULTS),
                    master && booleanValue(section, KEY_RELAX_IDENTIFIER_VALIDATORS, DEFAULT_RELAX_IDENTIFIER_VALIDATORS),
                    master);
        } catch (Throwable t) {
            warnOnce("could not read", file, t);
            return DEFAULTS;
        }
    }

    /**
     * A missing or wrong-typed key falls back to its default rather than failing the whole read —
     * one bad line must not silently revert the other three toggles.
     */
    private static boolean booleanValue(UnmodifiableConfig section, String key, boolean defaultValue) {
        try {
            Object value = section.get(key);
            if (value instanceof Boolean bool) {
                return bool;
            }
        } catch (Throwable ignored) {
            // Fall through to the default; this method is on the never-throw path.
        }
        return defaultValue;
    }

    /**
     * Resolves {@code config/buildingbridges/legendarysurvivaloverhaul-advisories.toml}.
     *
     * <p>Uses Forge's {@link FMLPaths#CONFIGDIR}: it is populated by {@code FMLLoader} during
     * launch setup, long before any mod class (including LSO's {@code Config}) is constructed, so
     * it IS reachable at the time these toggles are first read — and it is the only thing that
     * honours a non-default game directory (dev runs, MultiMC-style instances, dedicated servers
     * started from elsewhere). {@code Paths.get("config")} is a last-resort fallback for the
     * pathological case where the holder has not been initialised and {@code get()} hands back
     * null; it resolves against the process working directory, which is the game directory in every
     * normal launch but is NOT guaranteed to be.
     */
    private static Path resolveConfigFile() {
        Path configDir = null;
        try {
            configDir = FMLPaths.CONFIGDIR.get();
        } catch (Throwable ignored) {
            // FMLPaths not initialised (or unreachable from this classloader) — use the fallback.
        }
        if (configDir == null) {
            configDir = Paths.get("config");
        }
        return configDir.resolve(CONFIG_SUBDIR).resolve(CONFIG_FILE_NAME);
    }

    private static void warnOnce(String what, Path file, Throwable cause) {
        try {
            LOGGER.warn("[BuildingBridges] LSO early config: {} {}; using built-in defaults for the"
                            + " [{}] toggles (all true).",
                    what, file == null ? CONFIG_SUBDIR + "/" + CONFIG_FILE_NAME : file, SECTION, cause);
        } catch (Throwable ignored) {
            // Even logging must not be able to take the game down from here.
        }
    }

    private static Snapshot allOff() {
        return new Snapshot(false, false, false, false, false);
    }

    /** Never throws: reports the effective master once so the settings screen can show it. */
    private static void recordLatch(boolean active) {
        try {
            BridgeLatches.record(LATCH_ID, active);
        } catch (Throwable ignored) {
            // Runs at mixin time; even a missing helper class must not be able to take startup down.
        }
    }

    private record Snapshot(boolean fixInWaterDistanceKey,
                            boolean overridePerformanceDefaults,
                            boolean fixInvalidListDefaults,
                            boolean relaxIdentifierValidators,
                            boolean masterEnabled) {
    }
}
