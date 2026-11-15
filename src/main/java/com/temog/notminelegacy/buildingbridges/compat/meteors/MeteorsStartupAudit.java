package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only self-audit of the AE2 x Oh My Meteors setup, run once when a server has started and the compat is
 * active. It never edits any file. Two parts:
 *
 * 1. Config drift: reads config/ae2/common.json and config/ohmymeteors/ohmymeteors_config.toml as plain data and
 *    logs one WARN per setting that no longer matches what the compat's rulings expect (for example presses still
 *    spawning in AE2 meteorites, the End still a meteor dimension, or one of the six inputs behind the impact odds
 *    changed). A missing file is normal before the first launch of the other mod and is only logged at INFO.
 * 2. Template presence: asks the structure template manager for ohmymeteors:big/ae2_impact_a and _b and logs
 *    whether each loads.
 *
 * The result is kept so '/bb meteors status' can show it. No AE2 or OMM classes are referenced.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsStartupAudit {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsStartupAudit.class);

    private static final String OMM_SECTION_SPAWNING = "meteorSpawning";
    private static final String OMM_SECTION_BEHAVIOUR = "meteorBehaviourSection";
    private static final ResourceLocation THE_END = new ResourceLocation("minecraft", "the_end");

    /**
     * The six Oh My Meteors inputs behind the roughly 10.8% impact odds, with the defaults the odds were worked out for.
     * That figure covers only the static ae2_impact_a/b structure files; the procedural AE2 variants come on top of it.
     */
    private static final Map<String, Integer> ODDS_INPUTS = new LinkedHashMap<>();

    static {
        ODDS_INPUTS.put("natural_meteor_min_size", 1);
        ODDS_INPUTS.put("natural_meteor_max_size", 10);
        ODDS_INPUTS.put("max_medium_meteor_size", 7);
        ODDS_INPUTS.put("max_big_meteor_size", 20);
        ODDS_INPUTS.put("huge_meteor_chance", 100);
        ODDS_INPUTS.put("special_meteors_chance", 10);
    }

    private static final List<ResourceLocation> TEMPLATES = List.of(
            new ResourceLocation("ohmymeteors", "big/ae2_impact_a"),
            new ResourceLocation("ohmymeteors", "big/ae2_impact_b"));

    /** Findings of the latest audit, one plain sentence each. Empty means "no drift found". */
    private static volatile List<String> lastFindings = List.of();

    /** Latest template result lines ("ohmymeteors:big/ae2_impact_a: found"), empty before the first audit. */
    private static volatile List<String> lastTemplates = List.of();

    /** True once an audit has run in this JVM. */
    private static volatile boolean ran;

    private MeteorsStartupAudit() {}

    /** Config drift findings of the latest audit (never null). */
    public static List<String> lastFindings() {
        return lastFindings;
    }

    /** Template check lines of the latest audit (never null). */
    public static List<String> lastTemplates() {
        return lastTemplates;
    }

    /** True once the audit has run at least once. */
    public static boolean hasRun() {
        return ran;
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        try {
            if (!MeteorsCompatModule.isActive()) {
                return;
            }
            run(event.getServer());
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat startup audit failed; continuing", e);
        }
    }

    private static void run(MinecraftServer server) {
        List<String> findings = new ArrayList<>();
        try {
            Path configDir = FMLPaths.CONFIGDIR.get();
            auditAe2(configDir.resolve("ae2").resolve("common.json"), findings);
            auditOmm(configDir.resolve("ohmymeteors").resolve("ohmymeteors_config.toml"), findings);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat config audit could not run; skipping it", e);
        }
        auditVariantSeam(findings);
        List<String> templates = auditTemplates(server);

        lastFindings = List.copyOf(findings);
        lastTemplates = List.copyOf(templates);
        ran = true;

        if (findings.isEmpty()) {
            LOGGER.info("[BuildingBridges] Meteors compat config audit: no drift found");
        } else {
            for (String finding : findings) {
                LOGGER.warn("[BuildingBridges] Meteors compat config drift: {}", finding);
            }
            LOGGER.warn("[BuildingBridges] Meteors compat config audit: {} setting(s) differ from what the compat expects. "
                    + "Nothing was changed; edit the files with the game closed if you want them to match.", findings.size());
        }
    }

    // ---------------------------------------------------------------- AE2

    private static void auditAe2(Path file, List<String> findings) {
        if (Files.notExists(file)) {
            LOGGER.info("[BuildingBridges] Meteors audit: {} not found yet, skipping the AE2 settings check", file.getFileName());
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                return;
            }
            JsonElement worldGen = root.getAsJsonObject().get("worldGen");
            if (worldGen == null || !worldGen.isJsonObject()) {
                return;
            }
            JsonObject world = worldGen.getAsJsonObject();
            JsonElement presses = world.get("spawnPressesInMeteorites");
            if (presses != null && presses.isJsonPrimitive() && presses.getAsJsonPrimitive().isBoolean()
                    && presses.getAsBoolean()) {
                findings.add("ae2 common.json worldGen.spawnPressesInMeteorites is true, so AE2's own meteorites can still "
                        + "hand out processor presses; the compat expects false (presses only from impact cubes).");
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors audit: could not read {}; skipping the AE2 settings check", file, e);
        }
    }

    // ---------------------------------------------------------------- Oh My Meteors

    private static void auditOmm(Path file, List<String> findings) {
        if (Files.notExists(file)) {
            LOGGER.info("[BuildingBridges] Meteors audit: {} not found yet, skipping the Oh My Meteors settings check", file.getFileName());
            return;
        }
        UnmodifiableConfig root;
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            root = new TomlParser().parse(reader);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors audit: could not read {}; skipping the Oh My Meteors settings check", file, e);
            return;
        }

        UnmodifiableConfig spawning = section(root, OMM_SECTION_SPAWNING);
        UnmodifiableConfig behaviour = section(root, OMM_SECTION_BEHAVIOUR);

        if (spawning != null) {
            checkEndDimension(spawning, findings);
            Number chance = number(spawning, "meteor_spawn_chance");
            if (chance != null && chance.doubleValue() < 0) {
                findings.add("ohmymeteors meteor_spawn_chance is negative, so natural meteors are switched off and "
                        + "no impacts will ever supply AE2 materials.");
            }
            for (Map.Entry<String, Integer> input : ODDS_INPUTS.entrySet()) {
                Number value = number(spawning, input.getKey());
                if (value != null && value.doubleValue() != input.getValue()) {
                    findings.add("ohmymeteors " + input.getKey() + " is " + format(value) + " (default " + input.getValue()
                            + "); the odds of the static ae2_impact_a/b impacts (about 10.8% of meteors; the procedural AE2 variants "
                            + "come on top of that) were worked out for the default.");
                }
            }
        }
        if (behaviour != null) {
            Boolean structure = bool(behaviour, "meteor_structure");
            if (structure != null && !structure) {
                findings.add("ohmymeteors meteor_structure is false, so no impact structure is placed and no cube will appear.");
            }
            Boolean onlyAir = bool(behaviour, "only_replace_air");
            if (onlyAir != null && onlyAir) {
                findings.add("ohmymeteors only_replace_air is true, so an impact buried in rock may not place its cube.");
            }
            if (variantWanted()) {
                if (structure != null && !structure) {
                    findings.add("AE2 variant is inert: ohmymeteors meteor_structure is false, so Oh My Meteors places no structure "
                            + "and the AE2 meteors land as plain explosions.");
                }
                if (onlyAir != null && onlyAir) {
                    findings.add("AE2 variant is inert: ohmymeteors only_replace_air is true, but the AE2 landing site must carve terrain.");
                }
            }
        }
    }

    /**
     * Mirrors Oh My Meteors' own rule: in whitelist mode (dimension_list_mode true, the default) a dimension can have
     * meteors when it is in spawn_dimensions; in blacklist mode when it is NOT in the list.
     */
    private static void checkEndDimension(UnmodifiableConfig spawning, List<String> findings) {
        Object raw;
        try {
            raw = spawning.get("spawn_dimensions");
        } catch (RuntimeException e) {
            return;
        }
        if (!(raw instanceof List<?> list)) {
            return;
        }
        boolean listed = false;
        for (Object o : list) {
            if (o != null && THE_END.toString().equals(o.toString())) {
                listed = true;
                break;
            }
        }
        Boolean whitelist = bool(spawning, "dimension_list_mode");
        boolean endAllowed = (whitelist == null || whitelist) ? listed : !listed;
        if (endAllowed) {
            findings.add("ohmymeteors lets meteors spawn in the End (spawn_dimensions / dimension_list_mode); "
                    + "the compat expects the Overworld only. The End guard still cancels them at runtime while it is enabled.");
        }
    }

    // ---------------------------------------------------------------- AE2 variant

    /** True when the AE2 variant is switched on and can actually roll (chance above zero). */
    private static boolean variantWanted() {
        try {
            return MeteorsCompatConfig.ae2VariantEnabled() && MeteorsCompatConfig.ae2VariantChancePercent() > 0.0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Asks the reflection helper whether every Oh My Meteors member the AE2 variant needs can be found. Runs at
     * ServerStartedEvent, when the entity class is loaded. One finding per problem. Never throws.
     */
    private static void auditVariantSeam(List<String> findings) {
        if (!variantWanted()) {
            return;
        }
        try {
            List<String> problems = MeteorsOmmReflection.auditSeam();
            if (problems == null) {
                return;
            }
            for (String problem : problems) {
                // Optional members only lose a side feature, so they are worded as minor, not as a fault.
                boolean minor = problem != null && problem.startsWith("optional:");
                findings.add(minor ? "AE2 variant (minor): " + problem.substring("optional:".length()).trim()
                        : "AE2 variant: " + problem);
            }
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("[BuildingBridges] Meteors audit: AE2 variant seam check failed; skipping it", e);
            findings.add("AE2 variant: the Oh My Meteors seam check could not run (see the log).");
        }
    }

    // ---------------------------------------------------------------- templates

    private static List<String> auditTemplates(MinecraftServer server) {
        List<String> lines = new ArrayList<>();
        for (ResourceLocation id : TEMPLATES) {
            String state;
            try {
                boolean present = server.getStructureManager().get(id).isPresent();
                state = present ? "found" : "MISSING";
            } catch (RuntimeException e) {
                state = "could not be checked";
                LOGGER.warn("[BuildingBridges] Meteors audit: structure template check failed for {}", id, e);
            }
            lines.add(id + ": " + state);
            if ("found".equals(state)) {
                LOGGER.info("[BuildingBridges] Meteors audit: impact structure {} found", id);
            } else if ("MISSING".equals(state)) {
                LOGGER.warn("[BuildingBridges] Meteors audit: impact structure {} is MISSING (server pack registered: {}). "
                                + "AE2 impacts will not place their cube.",
                        id, MeteorsStatus.serverPackRegistered);
            }
        }
        return lines;
    }

    // ---------------------------------------------------------------- small readers

    private static UnmodifiableConfig section(UnmodifiableConfig root, String name) {
        try {
            Object o = root.get(name);
            return o instanceof UnmodifiableConfig c ? c : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Number number(UnmodifiableConfig c, String key) {
        try {
            Object o = c.get(key);
            return o instanceof Number n ? n : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Boolean bool(UnmodifiableConfig c, String key) {
        try {
            Object o = c.get(key);
            return o instanceof Boolean b ? b : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String format(Number n) {
        double d = n.doubleValue();
        return d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d);
    }
}
