package com.temog.notminelegacy.buildingbridges.effectswirl;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.mojang.logging.LogUtils;

import net.minecraftforge.fml.loading.FMLPaths;

import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Early-loading configuration for generated effect swirls.
 *
 * <p>This deliberately does not use {@code ForgeConfigSpec}: client pack discovery happens before
 * Forge loads normal configs during the first resource reload, while both the pack generator and
 * the common server behavior need the same values earlier. NightConfig is therefore invoked
 * directly, once, from a lazy holder. A missing file is written in UTF-8; an unreadable or
 * malformed file produces one warning and the complete default configuration.
 *
 * <p>Denylist entries are normalized to lower case and may be either exact effect ids or namespace
 * wildcards such as {@code somemod:*}. The built-in exclusions are owned by
 * {@link CoveredEffects}, not this user-editable list.
 */
public final class GeneratedSwirlConfig {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Path CONFIG_PATH = FMLPaths.CONFIGDIR.get()
            .resolve("buildingbridges")
            .resolve("generated-effect-swirls.toml");

    private static final String DEFAULT_FILE = """
            [generated_effect_swirls]
            # This entire feature only ever does anything when the "Particle Effects" mod
            # (modId particle_effects) is loaded -- see CoveredEffects for why. These settings
            # narrow that further; they can never turn the feature on without Particle Effects.
            #
            # Master switch for SERVER behavior: ambient emission + vanilla-swirl suppression.
            enabled = true
            # Extra exclusions on top of the built-ins. Exact ids or namespace wildcards: "somemod:*"
            denylist = []
            # CLIENT: set false to skip texture generation (existing valid pack still mounts).
            generate_textures = true
            """;

    private static final GeneratedSwirlConfig DEFAULTS =
            new GeneratedSwirlConfig(true, Set.of(), true);

    private static volatile GeneratedSwirlConfig cached;

    private final boolean enabled;
    private final Set<String> denylist;
    private final boolean generateTextures;

    private GeneratedSwirlConfig(boolean enabled, Set<String> denylist, boolean generateTextures) {
        this.enabled = enabled;
        this.denylist = denylist;
        this.generateTextures = generateTextures;
    }

    /** Returns the process-wide immutable snapshot, loading it on first use. */
    public static GeneratedSwirlConfig get() {
        GeneratedSwirlConfig current = cached;
        if (current == null) {
            synchronized (GeneratedSwirlConfig.class) {
                current = cached;
                if (current == null) {
                    current = load();
                    cached = current;
                }
            }
        }
        return current;
    }

    /**
     * Drops the cached snapshot so the next {@link #get()} re-reads the file. Called after the in-game
     * config screen rewrites the file. Consumers that cached derived data (the covered-effect set, the
     * mounted resource pack) still need a restart to pick the new values up.
     */
    public static synchronized void invalidate() {
        cached = null;
    }

    public boolean enabled() {
        return this.enabled;
    }

    /**
     * Returns normalized exact ids and namespace wildcards. Matching remains in
     * {@link CoveredEffects} so this class stays a data-only configuration snapshot.
     */
    public Set<String> denylist() {
        return this.denylist;
    }

    public boolean generateTextures() {
        return this.generateTextures;
    }

    private static GeneratedSwirlConfig load() {
        try {
            if (Files.notExists(CONFIG_PATH)) {
                writeDefaultFile();
                return DEFAULTS;
            }
            return readFile();
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not load generated effect swirl config {}; "
                    + "using defaults", CONFIG_PATH, exception);
            return DEFAULTS;
        }
    }

    private static void writeDefaultFile() throws IOException {
        Files.createDirectories(CONFIG_PATH.getParent());
        try {
            Files.writeString(CONFIG_PATH, DEFAULT_FILE, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException ignored) {
            // Another instance won the create race. Its complete file is the authoritative input.
        }
    }

    private static GeneratedSwirlConfig readFile() throws IOException {
        CommentedConfig root;
        try (BufferedReader reader = Files.newBufferedReader(CONFIG_PATH, StandardCharsets.UTF_8)) {
            root = new TomlParser().parse(reader);
        }

        Object rawSection = root.get("generated_effect_swirls");
        if (!(rawSection instanceof UnmodifiableConfig section)) {
            throw new IllegalArgumentException("Missing [generated_effect_swirls] table");
        }

        boolean enabled = booleanValue(section, "enabled", true);
        boolean generateTextures = booleanValue(section, "generate_textures", true);
        Set<String> denylist = denylistValue(section);
        return new GeneratedSwirlConfig(enabled, denylist, generateTextures);
    }

    private static boolean booleanValue(UnmodifiableConfig section, String key,
                                        boolean defaultValue) {
        Object value = section.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        throw new IllegalArgumentException(key + " must be a boolean");
    }

    private static Set<String> denylistValue(UnmodifiableConfig section) {
        Object value = section.get("denylist");
        if (value == null) {
            return Set.of();
        }
        if (!(value instanceof List<?> values)) {
            throw new IllegalArgumentException("denylist must be an array of strings");
        }

        Set<String> normalized = new LinkedHashSet<>();
        for (Object entry : values) {
            if (!(entry instanceof String string)) {
                throw new IllegalArgumentException("denylist must contain only strings");
            }
            String candidate = string.trim().toLowerCase(Locale.ROOT);
            if (!candidate.isEmpty()) {
                normalized.add(candidate);
            }
        }
        return Set.copyOf(normalized);
    }

}
