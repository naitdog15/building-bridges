package com.temog.notminelegacy.buildingbridges.spawn;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.SpawnFrameworkConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Loads {@code data/buildingbridges/spawn/<name>.json} files and builds {@link SpawnSpec}
 * instances, then publishes two derived views: {@link #declarativeSpecs()} (read by
 * {@code BuildingBridgesSpawnBiomeModifier}) and {@link #runtimeIndex()} (read by the runtime
 * spawn guard). See SPEC.md section 2 for the full JSON schema and section 3.5 for this class.
 *
 * <p>JSON format (every key documented in SPEC.md section 2.2):
 * <pre>{@code
 * {
 *   "doc": { ... },                          // ignored at runtime, free author prose
 *   "feature": "skreecher_otherside_lock",    // required, stable id used in every log line
 *   "require_mods": ["alexsmobs", "deeperdarker"],   // required; [] = "vanilla-only, always active"
 *   "enabled": true,                          // optional, default true
 *   "priority": 0,                            // optional, default 0 — ordering among BB specs only
 *   "entities": { "ids": [...], "tag": "..." },      // required, at least one of ids/tag
 *   "biomes": [ "a:b", "#c:d", { "type": "forge:and", "values": [...] } ],   // optional
 *   "dimensions": { "allow": [...], "deny": [...] }, // optional
 *   "spawn_reasons": ["natural", "chunk_generation"], // optional, default shown
 *   "operations": [ { "op": "lock" } ]        // required, non-empty
 * }
 * }</pre>
 *
 * <p><b>require_mods is mandatory, not optional.</b> A file missing the key is an author bug
 * (logged at ERROR) — the deliberate absence of gating is always spelled {@code []}, never
 * omission. Any listed mod that is not loaded discards the whole spec at DEBUG. Every other
 * per-id/per-op failure (an unresolved entity id, an unknown {@code op}, an unknown spawn
 * reason) is a soft skip at DEBUG so a partially-present mod set degrades cleanly. A spec that
 * ends up with zero resolved entity types, or zero surviving operations, is discarded whole —
 * SPEC.md section 2.3's "anchor validation decision": an orphaned spawn rule that silently does
 * nothing while reading as if it enforces something is worse than a spec that simply is not
 * indexed. Unknown top-level keys are ignored, so files may carry a documentation-only
 * {@code "doc"} object with zero runtime cost.
 *
 * <p><b>Tags are never dereferenced inside {@link #apply}.</b> Biome/dimension tag membership
 * ({@link SpawnSpec.BiomeSelector.Tag}) and the entity tag ({@link SpawnSpec#entityTag()}) are
 * stored as unresolved {@link TagKey}s. Tags are not bound while a reload listener's
 * {@code apply()} runs (SPEC.md section 0.2) — only {@code modify()} (after
 * {@code updateRegistryTags}) and the runtime guard may call {@code Holder#is(TagKey)}.
 *
 * <p><b>One deliberate deviation from the Ecosystem/Collision loader convention:</b> those two
 * log only {@code e.getMessage()} in their per-file catch, never the throwable. This loader logs
 * the throwable. An ecosystem spec that fails to load costs one mob some behaviour and is
 * noticed in play; a spawn spec that fails to load silently reverts a habitat rule, which is
 * invisible until someone notices a mob in the wrong place hours later. A stack trace is worth
 * more here than stylistic uniformity.
 *
 * <p><b>Known gap, left for the integrator:</b> SPEC.md section 3.5's reference pseudocode folds
 * {@code SpawnFrameworkConfig.runtimeGuardEnabled()} into {@link SpawnRuntimeIndex.RuntimeIndex#armed()}
 * and gates the drift WARN below on {@code SpawnFrameworkConfig.warnOnDeclarativeDrift()}. This
 * package (BP-1) is built and must compile before the config package (BP-4) exists, and no later
 * package is permitted to modify this file (build-plan file ownership), so those two config
 * reads are not wired here. {@code armed} instead reflects only "at least one surviving spec
 * contributed a runtime rule", and the drift WARN is unconditional. Both match the config
 * defaults ({@code runtimeGuardEnabled = true}, {@code warnOnDeclarativeDrift = true}) exactly,
 * so behaviour is correct for the shipped defaults; only a non-default config value would need a
 * follow-up edit to this file to take effect, and one is not expected to exist for these two
 * toggles today. {@code disabledFeatures} is likewise not consulted here for the same reason.
 */
public final class SpawnLoader extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson   GSON   = new Gson();

    private static final Set<MobSpawnType> DEFAULT_SPAWN_REASONS =
            Set.of(MobSpawnType.NATURAL, MobSpawnType.CHUNK_GENERATION);

    // Volatile references — swapped atomically on each reload so readers always see a complete
    // set of views, never a partially-built one. INDEX is published LAST of the four (below):
    // the runtime guard must never be able to arm against a half-built declarative view.
    private static volatile Map<ResourceLocation, SpawnSpec> SPECS       = Map.of();
    private static volatile List<SpawnSpec>                  DECLARATIVE = List.of();
    private static volatile int                               DECL_HASH   = 0;
    private static volatile SpawnRuntimeIndex.RuntimeIndex    INDEX       = SpawnRuntimeIndex.RuntimeIndex.EMPTY;

    /**
     * Stamped by {@code BuildingBridgesSpawnBiomeModifier} on the first {@code modify()} of a
     * server (SPEC.md section 3.3.3). {@code BAKED_HASH} is written before {@code BAKED} in
     * {@link #markBaked()}; {@code BAKED} is cleared before {@code BAKED_HASH} in
     * {@link #onServerStopped}. A sentinel value of {@code BAKED_HASH} cannot serve as the "has
     * this server baked yet" signal on its own, because a legitimate {@code DECL_HASH} may equal
     * any {@code int} — {@code BAKED} is the sole authority on that question.
     */
    private static volatile int     BAKED_HASH = 0;
    private static volatile boolean BAKED      = false;

    public SpawnLoader() {
        super(GSON, "spawn");
    }

    // ------------------------------------------------------------------ //
    //  Static API — read by the biome modifier, the runtime guard and     //
    //  the diagnostic                                                      //
    // ------------------------------------------------------------------ //

    @Nullable
    public static SpawnSpec get(ResourceLocation fileId) { return SPECS.get(fileId); }

    public static Collection<SpawnSpec> all() { return SPECS.values(); }

    /** Pre-sorted (priority desc, then feature asc); contains only specs with declarative work. */
    public static List<SpawnSpec> declarativeSpecs() { return DECLARATIVE; }

    public static SpawnRuntimeIndex.RuntimeIndex runtimeIndex() { return INDEX; }

    /**
     * Called by {@code BuildingBridgesSpawnBiomeModifier} on EVERY {@code modify()} of a server,
     * before any early return — idempotent per server, and cheap (one volatile boolean read)
     * after the first call. Must be reached even when there is no declarative work to do, or a
     * world that starts with zero declarative specs never stamps a baked hash and the drift WARN
     * below can never arm on the very world where the first spec is added by a later
     * {@code /reload} (SPEC.md section 3.3.4 step 2).
     */
    public static void markBaked() {
        if (BAKED) return;
        BAKED_HASH = DECL_HASH; // written first
        BAKED      = true;      // published last — the sole "has this server baked yet" signal
    }

    /**
     * Registered by {@code SpawnGuardEvents.register()} against {@link ServerStoppedEvent}.
     *
     * <p><b>Deliberately NOT the server-about-to-start event</b>, which is the obvious-looking
     * choice and is wrong: {@code handleServerAboutToStart} calls {@code runModifiers(server)} at
     * {@code ServerLifecycleHooks.java:97} and only posts that event at {@code :98} — after — so
     * resetting there would erase the stamp {@code runModifiers} had just written and permanently
     * disarm the drift diagnostic. (That event's class name is spelled out nowhere in this
     * package on purpose: a repo-wide grep for it is the regression gate proving this hook was
     * never wired to it. See BUILD_PLAN.md's BP-3 acceptance check 7.)
     *
     * <p>{@link ServerStoppedEvent} fires once per server, at teardown
     * — strictly between one server's last {@code modify()} and the next server's first
     * {@code apply()} — so a singleplayer client switching worlds cannot carry a false drift
     * stamp from world A into world B's first reload (SPEC.md section 3.3.4 step 2a).
     */
    public static void onServerStopped(ServerStoppedEvent event) {
        BAKED      = false; // cleared first
        BAKED_HASH = 0;
    }

    /** True when declarative rules have changed since the world was loaded. */
    public static boolean declarativeDrift() {
        return BAKED && BAKED_HASH != DECL_HASH;
    }

    // ------------------------------------------------------------------ //
    //  Reload                                                              //
    // ------------------------------------------------------------------ //

    @Override
    @SuppressWarnings("removal")
    protected void apply(Map<ResourceLocation, JsonElement> data,
                          ResourceManager manager,
                          ProfilerFiller profiler) {

        Map<ResourceLocation, SpawnSpec> loaded = new HashMap<>();

        // Whole-bridge master switch: off publishes empty views below (SPECS, DECLARATIVE, INDEX, hash), so the
        // guard stays disarmed and the drift bookkeeping stays coherent. Read at reload time, never earlier.
        boolean bridgeOn = SpawnFrameworkConfig.bridgeEnabled();
        if (!bridgeOn) {
            LOGGER.debug("[BuildingBridges/Spawn] master.enabled=false - loading no spawn specs");
        }

        for (Map.Entry<ResourceLocation, JsonElement> entry : (bridgeOn ? data : Map.<ResourceLocation, JsonElement>of()).entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject json = entry.getValue().getAsJsonObject();

                // require_mods is MANDATORY — its absence is an author bug, not a legitimate
                // "no gating" declaration (that is spelled with an explicit empty array).
                if (!json.has("require_mods")) {
                    LOGGER.error("[BuildingBridges/Spawn] {} — missing required key 'require_mods' "
                            + "(write [] for an ungated spec), skipping", fileId);
                    continue;
                }
                if (!allRequiredModsLoaded(json, fileId)) continue; // per-mod DEBUG already logged

                if (!GsonHelper.getAsBoolean(json, "enabled", true)) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — enabled=false, skipping", fileId);
                    continue;
                }

                String feature = GsonHelper.getAsString(json, "feature");

                // Force-disable by feature id from the framework TOML, so a live pack can bisect
                // a spawn problem without editing (or shadowing) the JSON in the jar.
                if (SpawnFrameworkConfig.DISABLED_FEATURES.get().contains(feature)) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — feature '{}' listed in disabledFeatures, skipping",
                            fileId, feature);
                    continue;
                }

                // Whole-spec config gate. Distinct from "enabled" above: that one is the pack
                // author's static switch inside the file, this one is the player's runtime toggle
                // in a bridge's own TOML (SPEC.md section 3.8.2). See SpawnConfigGates.
                String configGate = GsonHelper.getAsString(json, "config_gate", null);
                if (!SpawnConfigGates.isOpen(configGate)) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — config gate '{}' is closed, skipping",
                            fileId, configGate);
                    continue;
                }

                EntitySelection entities = resolveEntitySelection(json, fileId);
                if (entities == null) continue; // zero-types DEBUG already logged

                SpawnSpec.BiomeSelector biomes = json.has("biomes")
                        ? parseBiomeSelector(json.get("biomes"), fileId)
                        : null;

                SpawnSpec.DimensionSelector dimensions = parseDimensionSelector(json);

                Set<MobSpawnType> spawnReasons = parseSpawnReasons(json, fileId);

                List<SpawnOperation> operations = parseOperations(json, fileId);
                if (operations.isEmpty()) continue; // per-op DEBUG(s) already explain why

                int priority = GsonHelper.getAsInt(json, "priority", 0);

                SpawnSpec spec = new SpawnSpec(fileId, feature, priority,
                        entities.ids(), entities.tag(), biomes, dimensions, spawnReasons, operations,
                        GsonHelper.getAsString(json, "declarative_gate", null),
                        GsonHelper.getAsString(json, "runtime_gate", null));

                loaded.put(fileId, spec);
                LOGGER.debug("[BuildingBridges/Spawn] {} loaded ({} entity types, {} ops, scope={})",
                        fileId, entities.ids().size(), operations.size(), spec.reloadScope());

            } catch (Exception e) {
                // Logged with the throwable, not just e.getMessage() — see the class javadoc's
                // "deliberate deviation" note for why a spawn spec earns a full stack trace.
                LOGGER.error("[BuildingBridges/Spawn] Failed to load '{}'", fileId, e);
            }
        }

        // Build every derived view BEFORE publishing anything.
        List<SpawnSpec>                 decl  = sortedDeclarative(loaded);
        SpawnRuntimeIndex.RuntimeIndex   index = buildRuntimeIndex(loaded);
        int                              hash  = declarativeHash(decl);

        SPECS       = Map.copyOf(loaded);
        DECLARATIVE = List.copyOf(decl);
        DECL_HASH   = hash;
        INDEX       = index; // published LAST: the guard can never arm against a half-built view

        if (BAKED && BAKED_HASH != hash && SpawnFrameworkConfig.WARN_ON_DECLARATIVE_DRIFT.get()) {
            LOGGER.warn("[BuildingBridges/Spawn] declarative rules changed on reload; biome spawn data is "
                    + "baked at world load and will not update until the world is reloaded. "
                    + "Runtime locks/denies ARE live.");
        }

        LOGGER.info("[BuildingBridges/Spawn] Loaded {} spawn spec(s) — {} declarative, {} runtime rule(s), guard {}",
                loaded.size(), decl.size(), index.ruleCount(), index.armed() ? "ARMED" : "idle");
    }

    // ------------------------------------------------------------------ //
    //  Per-file parsing helpers                                           //
    // ------------------------------------------------------------------ //

    private static boolean allRequiredModsLoaded(JsonObject json, ResourceLocation fileId) {
        for (JsonElement el : json.getAsJsonArray("require_mods")) {
            String modId = el.getAsString();
            if (!ModList.get().isLoaded(modId)) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — required mod '{}' not loaded, discarding spec",
                        fileId, modId);
                return false;
            }
        }
        return true;
    }

    private record EntitySelection(Set<EntityType<?>> ids, @Nullable TagKey<EntityType<?>> tag) {}

    /**
     * Parses the required {@code entities} selector. Unresolvable ids are skipped at DEBUG
     * (mod not loaded, or a typo); a spec that resolves to zero types AND carries no tag is
     * discarded whole (SPEC.md section 2.3's stricter, CollisionLoader-style anchor validation
     * — a spawn rule that cannot possibly match anything must not be indexed as if it does).
     */
    @SuppressWarnings("removal")
    @Nullable
    private static EntitySelection resolveEntitySelection(JsonObject json, ResourceLocation fileId) {
        JsonObject entitiesJson = GsonHelper.getAsJsonObject(json, "entities"); // required — throws if absent

        Set<EntityType<?>> ids = new HashSet<>();
        if (entitiesJson.has("ids")) {
            for (JsonElement el : entitiesJson.getAsJsonArray("ids")) {
                ResourceLocation id = new ResourceLocation(el.getAsString());
                // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
                // not null, so a null check alone is dead; containsKey gates ids from absent mods.
                EntityType<?> type = ForgeRegistries.ENTITY_TYPES.containsKey(id)
                        ? ForgeRegistries.ENTITY_TYPES.getValue(id) : null;
                if (type != null) {
                    ids.add(type);
                } else {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — unknown entity type '{}' skipped (mod not loaded?)",
                            fileId, id);
                }
            }
        }

        TagKey<EntityType<?>> tag = null;
        if (entitiesJson.has("tag")) {
            String raw = GsonHelper.getAsString(entitiesJson, "tag");
            if (raw.startsWith("#")) raw = raw.substring(1);
            tag = TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(raw));
        }

        if (ids.isEmpty() && tag == null) {
            LOGGER.debug("[BuildingBridges/Spawn] {} — entities resolved to zero types (unknown ids, no tag), "
                    + "skipping", fileId);
            return null;
        }
        return new EntitySelection(ids, tag);
    }

    /**
     * Recursive biome-selector parse — a 1:1 mirror of Forge's HolderSet composite grammar
     * (SPEC.md section 2.4). An unrecognised composite {@code "type"} throws, deliberately: it
     * is caught by the per-file {@code catch} in {@link #apply}, producing exactly one ERROR
     * line for the whole file rather than silently dropping one branch of a selector tree.
     */
    @SuppressWarnings("removal")
    private static SpawnSpec.BiomeSelector parseBiomeSelector(JsonElement el, ResourceLocation fileId) {
        if (el.isJsonArray()) {
            List<SpawnSpec.BiomeSelector> values = new ArrayList<>();
            for (JsonElement child : el.getAsJsonArray()) values.add(parseBiomeSelector(child, fileId));
            return new SpawnSpec.BiomeSelector.Or(values);
        }
        if (el.isJsonPrimitive()) {
            String raw = el.getAsString();
            if (raw.startsWith("#")) {
                return new SpawnSpec.BiomeSelector.Tag(
                        TagKey.create(Registries.BIOME, new ResourceLocation(raw.substring(1))));
            }
            return new SpawnSpec.BiomeSelector.Id(new ResourceLocation(raw));
        }

        JsonObject obj  = el.getAsJsonObject();
        String     type = GsonHelper.getAsString(obj, "type");
        return switch (type) {
            case "forge:any" -> new SpawnSpec.BiomeSelector.Any();
            case "forge:and" -> new SpawnSpec.BiomeSelector.And(parseSelectorList(obj, "values", fileId));
            case "forge:or"  -> new SpawnSpec.BiomeSelector.Or(parseSelectorList(obj, "values", fileId));
            case "forge:not" -> new SpawnSpec.BiomeSelector.Not(
                    parseBiomeSelector(GsonHelper.getNonNull(obj, "value"), fileId));
            default -> throw new JsonSyntaxException(
                    "Unknown biome selector composite type '" + type + "' in " + fileId);
        };
    }

    private static List<SpawnSpec.BiomeSelector> parseSelectorList(JsonObject obj, String key, ResourceLocation fileId) {
        List<SpawnSpec.BiomeSelector> result = new ArrayList<>();
        for (JsonElement child : GsonHelper.getAsJsonArray(obj, key)) result.add(parseBiomeSelector(child, fileId));
        return result;
    }

    /** Both keys optional; the {@code dimensions} object itself optional — SPEC.md section 2.5. */
    private static SpawnSpec.DimensionSelector parseDimensionSelector(JsonObject json) {
        if (!json.has("dimensions")) return SpawnSpec.DimensionSelector.ANY;
        JsonObject section = GsonHelper.getAsJsonObject(json, "dimensions");
        return new SpawnSpec.DimensionSelector(
                parseDimensionKeys(section, "allow"), parseDimensionKeys(section, "deny"));
    }

    @SuppressWarnings("removal")
    private static Set<ResourceKey<Level>> parseDimensionKeys(JsonObject section, String key) {
        if (!section.has(key)) return Set.of();
        Set<ResourceKey<Level>> result = new HashSet<>();
        for (JsonElement el : section.getAsJsonArray(key)) {
            result.add(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(el.getAsString())));
        }
        return result;
    }

    /**
     * Default is exactly {@code {NATURAL, CHUNK_GENERATION}} — SPEC.md section 2.7 — applied
     * only when the key is absent. An unknown reason string is skipped at DEBUG rather than
     * failing the file; if every entry the author wrote is unknown, the resulting set is empty
     * on purpose (an inert rule), not silently replaced by the default.
     */
    private static Set<MobSpawnType> parseSpawnReasons(JsonObject json, ResourceLocation fileId) {
        if (!json.has("spawn_reasons")) return DEFAULT_SPAWN_REASONS;
        Set<MobSpawnType> result = EnumSet.noneOf(MobSpawnType.class);
        for (JsonElement el : json.getAsJsonArray("spawn_reasons")) {
            String raw = el.getAsString();
            try {
                result.add(MobSpawnType.valueOf(raw.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — unknown spawn reason '{}' skipped", fileId, raw);
            }
        }
        return Set.copyOf(result);
    }

    /**
     * Required, non-empty. An entry with an unknown {@code "op"} is skipped at DEBUG rather than
     * failing the whole file; if every entry turns out invalid the returned list is empty and
     * the caller discards the spec (SPEC.md section 3.5 step 8) — with no second log line, since
     * the per-op DEBUG(s) already explain why.
     */
    private static List<SpawnOperation> parseOperations(JsonObject json, ResourceLocation fileId) {
        JsonArray array = GsonHelper.getAsJsonArray(json, "operations"); // required — throws if absent
        List<SpawnOperation> result = new ArrayList<>();
        for (JsonElement el : array) {
            JsonObject opJson = el.getAsJsonObject();
            String     op     = GsonHelper.getAsString(opJson, "op");
            SpawnOperation parsed = parseOperation(op, opJson, fileId);
            if (parsed != null) result.add(parsed);
        }
        return result;
    }

    @Nullable
    private static SpawnOperation parseOperation(String op, JsonObject opJson, ResourceLocation fileId) {
        return switch (op) {
            case "add" -> {
                int minCount = GsonHelper.getAsInt(opJson, "min_count", 1);
                yield new SpawnOperation.Add(
                        requireMobCategory(opJson, fileId),
                        GsonHelper.getAsInt(opJson, "weight"),
                        minCount,
                        GsonHelper.getAsInt(opJson, "max_count", minCount));
            }
            case "remove" -> new SpawnOperation.Remove();
            case "set_weight" -> new SpawnOperation.SetWeight(GsonHelper.getAsInt(opJson, "weight"));
            case "scale_weight" -> new SpawnOperation.ScaleWeight(
                    GsonHelper.getAsDouble(opJson, "factor"),
                    GsonHelper.getAsInt(opJson, "min_weight", 1),
                    GsonHelper.getAsInt(opJson, "max_weight", 1000));
            case "set_count" -> parseSetCount(opJson, fileId);
            case "set_spawn_cost" -> new SpawnOperation.SetSpawnCost(
                    GsonHelper.getAsDouble(opJson, "energy_budget"),
                    GsonHelper.getAsDouble(opJson, "charge"));
            case "clear_spawn_cost" -> new SpawnOperation.ClearSpawnCost();
            case "set_creature_probability" -> new SpawnOperation.SetCreatureProbability(
                    GsonHelper.getAsFloat(opJson, "probability"));
            case "lock" -> new SpawnOperation.Lock();
            case "deny" -> new SpawnOperation.Deny();
            default -> {
                LOGGER.debug("[BuildingBridges/Spawn] {} — unknown operation '{}' skipped", fileId, op);
                yield null;
            }
        };
    }

    /** At least one of {@code min_count}/{@code max_count} is required — SPEC.md section 2.6. */
    @Nullable
    private static SpawnOperation parseSetCount(JsonObject opJson, ResourceLocation fileId) {
        Integer minCount = opJson.has("min_count") ? GsonHelper.getAsInt(opJson, "min_count") : null;
        Integer maxCount = opJson.has("max_count") ? GsonHelper.getAsInt(opJson, "max_count") : null;
        if (minCount == null && maxCount == null) {
            LOGGER.debug("[BuildingBridges/Spawn] {} — set_count with neither min_count nor max_count, skipped",
                    fileId);
            return null;
        }
        return new SpawnOperation.SetCount(minCount, maxCount);
    }

    private static MobCategory requireMobCategory(JsonObject opJson, ResourceLocation fileId) {
        String name = GsonHelper.getAsString(opJson, "category");
        MobCategory category = MobCategory.byName(name);
        if (category == null) {
            throw new JsonSyntaxException("Unknown MobCategory '" + name + "' in " + fileId);
        }
        return category;
    }

    // ------------------------------------------------------------------ //
    //  Derived-view construction — runs once per reload, after every       //
    //  file has been parsed and before anything is published               //
    // ------------------------------------------------------------------ //

    private static List<SpawnSpec> sortedDeclarative(Map<ResourceLocation, SpawnSpec> loaded) {
        List<SpawnSpec> result = new ArrayList<>();
        for (SpawnSpec spec : loaded.values()) {
            if (!spec.hasDeclarativeWork()) continue;
            // Per-layer config gate: closing it drops the spec's biome edits but leaves any
            // runtime lock it also carries armed. Evaluated here, once per reload, so the
            // modifier itself never pays for it while walking every biome in the registry.
            if (!SpawnConfigGates.isOpen(spec.declarativeGate())) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — declarative gate '{}' closed, not applied to biome data",
                        spec.fileId(), spec.declarativeGate());
                continue;
            }
            result.add(spec);
        }
        // Higher priority runs first; ties broken by feature string order for determinism.
        result.sort(Comparator.comparingInt(SpawnSpec::priority).reversed()
                .thenComparing(SpawnSpec::feature));
        return result;
    }

    private static SpawnRuntimeIndex.RuntimeIndex buildRuntimeIndex(Map<ResourceLocation, SpawnSpec> loaded) {
        // Master switch (SPEC.md section 3.4.3). Returning EMPTY rather than filtering later is
        // what makes "guard disabled" cost exactly the same as "no rules loaded" on the spawn hot
        // path: one volatile read, one armed() branch, return.
        if (!SpawnFrameworkConfig.RUNTIME_GUARD_ENABLED.get()) {
            LOGGER.debug("[BuildingBridges/Spawn] runtimeGuardEnabled=false — runtime guard left disarmed");
            return SpawnRuntimeIndex.RuntimeIndex.EMPTY;
        }

        Map<EntityType<?>, List<SpawnRuntimeIndex.RuntimeRule>> byEntity = new HashMap<>();
        List<SpawnRuntimeIndex.RuntimeRule> tagRules = new ArrayList<>();
        Set<MobSpawnType> anyReason = EnumSet.noneOf(MobSpawnType.class);
        int ruleCount = 0;

        for (SpawnSpec spec : loaded.values()) {
            // Per-layer config gate, mirroring sortedDeclarative's: closing this one drops the
            // spec's lock/deny rules while leaving its biome edits (already baked at world load)
            // untouched. Unlike the declarative half, this one IS live on a /reload.
            if (!SpawnConfigGates.isOpen(spec.runtimeGate())) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — runtime gate '{}' closed, no runtime rule registered",
                        spec.fileId(), spec.runtimeGate());
                continue;
            }
            for (SpawnOperation op : spec.operations()) {
                SpawnRuntimeIndex.RuntimeRule.Kind kind;
                if (op instanceof SpawnOperation.Lock) {
                    kind = SpawnRuntimeIndex.RuntimeRule.Kind.LOCK;
                } else if (op instanceof SpawnOperation.Deny) {
                    kind = SpawnRuntimeIndex.RuntimeRule.Kind.DENY;
                } else {
                    continue;
                }

                SpawnRuntimeIndex.RuntimeRule rule = new SpawnRuntimeIndex.RuntimeRule(
                        spec.feature(), kind, spec.biomes(), spec.dimensions(), spec.spawnReasons(), spec.entityTag());
                ruleCount++;
                anyReason.addAll(spec.spawnReasons());

                for (EntityType<?> type : spec.resolvedEntities()) {
                    byEntity.computeIfAbsent(type, t -> new ArrayList<>()).add(rule);
                }
                if (spec.entityTag() != null) tagRules.add(rule);
            }
        }

        if (ruleCount == 0) return SpawnRuntimeIndex.RuntimeIndex.EMPTY;

        Map<EntityType<?>, List<SpawnRuntimeIndex.RuntimeRule>> frozenByEntity = new HashMap<>();
        for (Map.Entry<EntityType<?>, List<SpawnRuntimeIndex.RuntimeRule>> e : byEntity.entrySet()) {
            frozenByEntity.put(e.getKey(), List.copyOf(e.getValue()));
        }

        return new SpawnRuntimeIndex.RuntimeIndex(
                true, Collections.unmodifiableMap(frozenByEntity), List.copyOf(tagRules),
                Set.copyOf(anyReason), ruleCount);
    }

    /**
     * A stable, order-sensitive combination of every surviving declarative spec's operations,
     * selectors and entity sets, compared against {@link #BAKED_HASH} to detect a {@code
     * /reload} that changed declarative rules after biome data was already baked (SPEC.md
     * section 3.3.3). {@code decl} is pre-sorted, so the hash is deterministic for a given set
     * of loaded files regardless of datapack enumeration order.
     */
    private static int declarativeHash(List<SpawnSpec> decl) {
        int hash = 1;
        for (SpawnSpec spec : decl) {
            hash = 31 * hash + Objects.hash(spec.feature(), spec.operations(), spec.biomes(),
                    spec.resolvedEntities(), spec.entityTag(), spec.dimensions());
        }
        return hash;
    }
}
