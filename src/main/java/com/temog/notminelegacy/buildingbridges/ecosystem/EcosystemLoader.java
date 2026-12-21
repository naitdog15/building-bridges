package com.temog.notminelegacy.buildingbridges.ecosystem;

import com.temog.notminelegacy.buildingbridges.config.toggle.EcosystemEngineToggle;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads {@code data/<namespace>/ecosystem/<name>.json} files and builds
 * {@link EcosystemSpec} instances keyed by the {@code entity_type} field.
 *
 * JSON format:
 * <pre>{@code
 * {
 *   "entity_type": "naturalist:bear",
 *   "small_prey":  ["minecraft:salmon", "minecraft:rabbit"],
 *   "large_prey":  ["alexsmobs:capybara"],
 *   "threats":     [],
 *   "neutral":     ["naturalist:bear", "alexsmobs:grizzly_bear"],
 *   "fears":       []
 * }
 * }</pre>
 *
 * small_prey  — entities temper 1-2 bears will hunt
 * large_prey  — entities only temper 3+ bears will hunt
 * threats     — entities temper 4-5 bears aggro on sight; entries may also be objects
 *               ({@code {"id","condition","range"}}) whose qualifier lands in
 *               {@link EcosystemSpec#getThreatCondition}
 * neutral     — allied species (never hunted or food-raided)
 * fears       — species this mob flees
 * juvenile_prey / air_prey / toxic_prey / mobbing_targets / repels / symbiotes / nest_raiders /
 * scavenge_targets — additional entity-id lists (see {@link EcosystemSpec})
 * wounded_prey / defense_response / defensive_kick / defensive_contact_effect /
 * retaliation / scavenge_items — behaviour sections (see the {@link EcosystemSpec}
 *               nested classes); parsed and stored for future consuming goals
 * herbivore_food_targets — optional object: block-based food for herbivores
 *               ({@code blocks}, {@code tags}, {@code animation}, {@code consume_behavior},
 *               {@code cooldown_ticks}, {@code heal_amount}, {@code pollinate},
 *               {@code forage_drops}) — see {@link EcosystemSpec.HerbivoreFoodTargets}
 * sleep_cycle — optional object: rest windows, shelter rules, wake triggers and optional
 *               per-kind sleep {@code sounds} (see {@link EcosystemSpec.SleepCycle}). Parsed by
 *               {@code resolveSleepCycle} with its OWN try/catch: a malformed section logs one
 *               WARN naming the file and is dropped (null), the rest of the profile still loads.
 *               Numeric values are clamped, not rejected; unknown wake-trigger names, unknown
 *               sound kinds and unknown block ids are dropped.
 *
 * All sets hold pre-resolved EntityType references — O(1) contains checks at runtime,
 * no string parsing or registry indirection per goal tick.
 * Optional-mod entries that cannot be resolved are silently skipped.
 *
 * Unknown top-level keys are ignored, so files may carry a documentation-only
 * {@code "doc"} object (habitat, diet notes, drop decisions, ...) with zero runtime cost.
 */
public class EcosystemLoader extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson   GSON   = new Gson();

    // Volatile reference — swapped atomically on each reload so goals always see a
    // complete map, never a partially-built one.
    private static volatile Map<ResourceLocation, EcosystemSpec> SPECS = Map.of();

    public EcosystemLoader() {
        super(GSON, "ecosystem");
    }

    // ------------------------------------------------------------------ //
    //  Static API — called by goals at runtime                            //
    // ------------------------------------------------------------------ //

    /** Returns the spec for the given entity type, or {@code null} if none is loaded. */
    @Nullable
    public static EcosystemSpec get(ResourceLocation entityTypeId) {
        if (!EcosystemEngineToggle.on()) return null;
        return SPECS.get(entityTypeId);
    }

    // ------------------------------------------------------------------ //
    //  Reload                                                              //
    // ------------------------------------------------------------------ //

    @Override
    @SuppressWarnings("removal")
    protected void apply(Map<ResourceLocation, JsonElement> data,
                         ResourceManager manager,
                         ProfilerFiller profiler) {

        Map<ResourceLocation, EcosystemSpec> loaded = new HashMap<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject json = entry.getValue().getAsJsonObject();

                String entityTypeStr = GsonHelper.getAsString(json, "entity_type");
                ResourceLocation entityTypeId = new ResourceLocation(entityTypeStr);

                EcosystemSpec.Builder b = new EcosystemSpec.Builder();
                b.smallPrey       = resolveTypes(json, "small_prey",       fileId);
                b.largePrey       = resolveTypes(json, "large_prey",       fileId);
                b.waterPrey       = resolveTypes(json, "water_prey",       fileId);
                b.youngThreats    = resolveTypes(json, "young_threats",    fileId);
                b.neutral         = resolveTypes(json, "neutral",          fileId);
                b.fears           = resolveTypes(json, "fears",            fileId);
                b.juvenilePrey    = resolveTypes(json, "juvenile_prey",    fileId);
                b.airPrey         = resolveTypes(json, "air_prey",         fileId);
                b.toxicPrey       = resolveTypes(json, "toxic_prey",       fileId);
                b.mobbingTargets  = resolveTypes(json, "mobbing_targets",  fileId);
                b.repels          = resolveTypes(json, "repels",           fileId);
                b.symbiotes       = resolveTypes(json, "symbiotes",        fileId);
                b.nestRaiders     = resolveTypes(json, "nest_raiders",     fileId);
                b.scavengeTargets = resolveTypes(json, "scavenge_targets", fileId);

                Map<EntityType<?>, EcosystemSpec.ThreatCondition> threatConditions = new HashMap<>();
                b.threats          = resolveThreats(json, threatConditions, fileId);
                b.threatConditions = threatConditions;

                b.woundedPrey            = resolveWoundedPrey(json, fileId);
                b.defenseResponse        = GsonHelper.getAsString(json, "defense_response", EcosystemSpec.RESPONSE_FLEE);
                b.defensiveKick          = resolveDefensiveKick(json);
                b.defensiveContactEffect = resolveContactEffect(json, fileId);
                b.retaliation            = resolveRetaliation(json);
                b.scavengeItems          = resolveScavengeItems(json, fileId);
                b.herbivoreFoodTargets   = resolveHerbivoreFood(json, fileId);
                // Never throws: a bad sleep_cycle must not drop the rest of this profile.
                b.sleepCycle             = resolveSleepCycle(json, fileId);

                loaded.put(entityTypeId, b.build());
                LOGGER.debug("[BuildingBridges/Ecosystem] {}: {} small-prey, {} large-prey, {} water-prey, {} threats, {} young-threats, {} neutral, {} fears, herbivore-food={}",
                        entityTypeId, b.smallPrey.size(), b.largePrey.size(), b.waterPrey.size(), b.threats.size(), b.youngThreats.size(), b.neutral.size(), b.fears.size(),
                        b.herbivoreFoodTargets == null ? "none" : b.herbivoreFoodTargets.blocks.size() + " blocks + " + b.herbivoreFoodTargets.tags.size() + " tags");

            } catch (Exception e) {
                LOGGER.error("[BuildingBridges/Ecosystem] Failed to load '{}': {}", fileId, e.getMessage());
            }
        }

        SPECS = Map.copyOf(loaded);
        LOGGER.info("[BuildingBridges/Ecosystem] Loaded {} spec(s)", SPECS.size());
    }

    /**
     * Parses {@code threats}, whose entries are plain id strings (unconditional — the
     * original format) or objects {@code {"id","condition","range"}}. Object-form ids land
     * in the returned set exactly like plain ones; their qualifier is added to
     * {@code conditionsOut} so condition-aware consumers can scope the aggro.
     */
    @SuppressWarnings("removal")
    private static Set<EntityType<?>> resolveThreats(JsonObject json,
                                                     Map<EntityType<?>, EcosystemSpec.ThreatCondition> conditionsOut,
                                                     ResourceLocation fileId) {
        if (!json.has("threats")) return Set.of();
        Set<EntityType<?>> result = new HashSet<>();
        for (JsonElement el : json.getAsJsonArray("threats")) {
            String idStr;
            EcosystemSpec.ThreatCondition condition = null;
            if (el.isJsonObject()) {
                JsonObject obj = el.getAsJsonObject();
                idStr = GsonHelper.getAsString(obj, "id");
                condition = new EcosystemSpec.ThreatCondition(
                        GsonHelper.getAsString(obj, "condition", EcosystemSpec.ThreatCondition.TARGET_IN_WATER),
                        GsonHelper.getAsInt(obj, "range", 16));
            } else {
                idStr = el.getAsString();
            }
            ResourceLocation id = new ResourceLocation(idStr);
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.containsKey(id)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(id) : null;
            if (type != null) {
                result.add(type);
                if (condition != null) conditionsOut.put(type, condition);
            } else {
                LOGGER.debug("[BuildingBridges/Ecosystem] {} — unknown entity type '{}' skipped (mod not loaded?)",
                        fileId, id);
            }
        }
        return result;
    }

    /** Parses the optional {@code wounded_prey} object; absent "entities" = any-species gate. */
    @Nullable
    private static EcosystemSpec.WoundedPrey resolveWoundedPrey(JsonObject json, ResourceLocation fileId) {
        if (!json.has("wounded_prey")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "wounded_prey");
        boolean anySpecies = !section.has("entities");
        Set<EntityType<?>> entities = resolveTypes(section, "entities", fileId);
        Set<EntityType<?>> exclude  = resolveTypes(section, "exclude",  fileId);
        float healthFraction = GsonHelper.getAsFloat(section, "health_fraction", 0.30F);
        int   range          = GsonHelper.getAsInt(section, "range", 16);
        return new EcosystemSpec.WoundedPrey(entities, anySpecies, exclude, healthFraction, range);
    }

    /** Parses the optional {@code defensive_kick} object. */
    @Nullable
    private static EcosystemSpec.DefensiveKick resolveDefensiveKick(JsonObject json) {
        if (!json.has("defensive_kick")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "defensive_kick");
        return new EcosystemSpec.DefensiveKick(
                GsonHelper.getAsString(section, "targets", "fears"),
                GsonHelper.getAsFloat(section, "damage", 4.0F),
                GsonHelper.getAsFloat(section, "knockback", 1.0F),
                GsonHelper.getAsInt(section, "cooldown_ticks", 40),
                GsonHelper.getAsBoolean(section, "pursue", false));
    }

    /**
     * Parses the optional {@code defensive_contact_effect} object. The effect is
     * pre-resolved; an unknown effect id drops the section with a debug log.
     */
    @SuppressWarnings("removal")
    @Nullable
    private static EcosystemSpec.DefensiveContactEffect resolveContactEffect(JsonObject json, ResourceLocation fileId) {
        if (!json.has("defensive_contact_effect")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "defensive_contact_effect");
        ResourceLocation effectId = new ResourceLocation(GsonHelper.getAsString(section, "effect"));
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(effectId);
        if (effect == null) {
            LOGGER.debug("[BuildingBridges/Ecosystem] {} — unknown mob effect '{}', defensive_contact_effect skipped",
                    fileId, effectId);
            return null;
        }
        return new EcosystemSpec.DefensiveContactEffect(
                effect,
                GsonHelper.getAsInt(section, "duration_ticks", 100),
                GsonHelper.getAsInt(section, "amplifier", 0),
                GsonHelper.getAsString(section, "trigger",
                        EcosystemSpec.DefensiveContactEffect.TRIGGER_ON_HURT_BY_LIVING));
    }

    /** Parses the optional {@code retaliation} object. */
    @Nullable
    private static EcosystemSpec.Retaliation resolveRetaliation(JsonObject json) {
        if (!json.has("retaliation")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "retaliation");
        return new EcosystemSpec.Retaliation(
                GsonHelper.getAsBoolean(section, "when_hurt", true),
                GsonHelper.getAsInt(section, "escalation_radius", 0));
    }

    /**
     * Parses the optional {@code scavenge_items} object. Unknown item ids are skipped
     * with a debug log; item tags are created unresolved (a leading '#' is tolerated).
     */
    @SuppressWarnings("removal")
    @Nullable
    private static EcosystemSpec.ScavengeItems resolveScavengeItems(JsonObject json, ResourceLocation fileId) {
        if (!json.has("scavenge_items")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "scavenge_items");

        Set<Item> items = new HashSet<>();
        if (section.has("items")) {
            for (JsonElement el : section.getAsJsonArray("items")) {
                ResourceLocation id = new ResourceLocation(el.getAsString());
                if (ForgeRegistries.ITEMS.containsKey(id)) {
                    items.add(ForgeRegistries.ITEMS.getValue(id));
                } else {
                    LOGGER.debug("[BuildingBridges/Ecosystem] {} — unknown scavenge item '{}' skipped (mod not loaded?)",
                            fileId, id);
                }
            }
        }

        List<TagKey<Item>> tags = new ArrayList<>();
        if (section.has("tags")) {
            for (JsonElement el : section.getAsJsonArray("tags")) {
                String raw = el.getAsString();
                if (raw.startsWith("#")) raw = raw.substring(1);
                tags.add(TagKey.create(Registries.ITEM, new ResourceLocation(raw)));
            }
        }

        return new EcosystemSpec.ScavengeItems(items, tags,
                GsonHelper.getAsFloat(section, "heal_amount", 1.0F),
                GsonHelper.getAsInt(section, "cooldown_ticks", 400),
                GsonHelper.getAsBoolean(section, "triggers_breeding", false));
    }

    /**
     * Parses the optional {@code herbivore_food_targets} object.
     * Unknown block IDs are skipped with a debug log (optional mods / typos never crash);
     * tags are created unresolved — an unbound tag simply matches nothing at runtime.
     * Returns null when the section is absent so consumers can fast-exit.
     */
    @SuppressWarnings("removal")
    @Nullable
    private static EcosystemSpec.HerbivoreFoodTargets resolveHerbivoreFood(JsonObject json, ResourceLocation fileId) {
        if (!json.has("herbivore_food_targets")) return null;
        JsonObject section = GsonHelper.getAsJsonObject(json, "herbivore_food_targets");

        Set<Block> blocks = new HashSet<>();
        if (section.has("blocks")) {
            for (JsonElement el : section.getAsJsonArray("blocks")) {
                ResourceLocation id = new ResourceLocation(el.getAsString());
                Block block = ForgeRegistries.BLOCKS.getValue(id);
                // Forge's registry returns AIR for unknown keys — treat that as "not found"
                // unless air was literally requested (it never should be).
                if (block != null && (ForgeRegistries.BLOCKS.containsKey(id))) {
                    blocks.add(block);
                } else {
                    LOGGER.debug("[BuildingBridges/Ecosystem] {} — unknown food block '{}' skipped (mod not loaded?)",
                            fileId, id);
                }
            }
        }

        List<TagKey<Block>> tags = new ArrayList<>();
        if (section.has("tags")) {
            for (JsonElement el : section.getAsJsonArray("tags")) {
                tags.add(TagKey.create(Registries.BLOCK, new ResourceLocation(el.getAsString())));
            }
        }

        String  animation       = GsonHelper.getAsString(section, "animation", "eat");
        String  consumeBehavior = GsonHelper.getAsString(section, "consume_behavior",
                EcosystemSpec.HerbivoreFoodTargets.CONSUME_EAT);
        int     cooldownTicks   = GsonHelper.getAsInt(section, "cooldown_ticks", 200);
        float   healAmount      = GsonHelper.getAsFloat(section, "heal_amount", 0.0F);
        boolean pollinate       = GsonHelper.getAsBoolean(section, "pollinate", false);
        boolean forageDrops     = GsonHelper.getAsBoolean(section, "forage_drops", false);

        return new EcosystemSpec.HerbivoreFoodTargets(blocks, tags, animation, consumeBehavior,
                cooldownTicks, healAmount, pollinate, forageDrops);
    }

    // ------------------------------------------------------------------ //
    //  sleep_cycle                                                         //
    // ------------------------------------------------------------------ //

    /**
     * Parses the optional {@code sleep_cycle} object. UNLIKE every other section parser this one
     * catches its own exceptions: every other parser throws on a wrong JSON type and the single
     * per-file try/catch in {@link #apply} then drops the WHOLE profile (fears included). A bad
     * sleep_cycle must never do that, so it logs one WARN naming the file and returns null; the
     * rest of the profile loads normally.
     *
     * <p>Rejected (section dropped): wrong JSON types, unknown {@code strategy}, unknown
     * {@code activity_pattern}, no valid rest window (a window with {@code start == end} is
     * skipped). Clamped (never rejected): all numeric ranges. Dropped with a WARN: unknown
     * wake-trigger names, unknown sound kinds. Dropped quietly: unknown block ids.
     */
    @Nullable
    private static EcosystemSpec.SleepCycle resolveSleepCycle(JsonObject json, ResourceLocation fileId) {
        if (!json.has("sleep_cycle")) return null;
        try {
            return parseSleepCycle(GsonHelper.getAsJsonObject(json, "sleep_cycle"), fileId);
        } catch (Exception e) {
            LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle rejected ({}: {}); the rest of the profile is kept",
                    fileId, e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }

    /** Throws on a rejectable section; the caller ({@link #resolveSleepCycle}) turns that into one WARN. */
    private static EcosystemSpec.SleepCycle parseSleepCycle(JsonObject section, ResourceLocation fileId) {
        String pattern = GsonHelper.getAsString(section, "activity_pattern", EcosystemSpec.SleepCycle.PATTERN_DIURNAL);
        if (!EcosystemSpec.SleepCycle.PATTERN_DIURNAL.equals(pattern)
                && !EcosystemSpec.SleepCycle.PATTERN_NOCTURNAL.equals(pattern)
                && !EcosystemSpec.SleepCycle.PATTERN_CREPUSCULAR.equals(pattern)) {
            throw new IllegalArgumentException("unknown activity_pattern '" + pattern + "'");
        }

        List<EcosystemSpec.RestWindow> windows = new ArrayList<>();
        if (section.has("rest_windows")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(section, "rest_windows")) {
                if (!el.isJsonObject()) continue;
                JsonObject w = el.getAsJsonObject();
                if (!w.has("start") || !w.has("end")) continue;
                int start = clampInt(GsonHelper.getAsInt(w, "start"), 0, 23999);
                int end   = clampInt(GsonHelper.getAsInt(w, "end"),   0, 23999);
                if (start == end) continue; // empty / ambiguous window
                windows.add(new EcosystemSpec.RestWindow(start, end));
            }
        }
        if (windows.isEmpty()) {
            throw new IllegalArgumentException("no valid rest_windows entry");
        }

        int minRest = clampInt(GsonHelper.getAsInt(section, "min_rest_ticks", 2400), 200, 24000);
        int maxRest = clampInt(GsonHelper.getAsInt(section, "max_rest_ticks", 6000), 200, 24000);
        if (maxRest < minRest) maxRest = minRest;
        int jitter   = clampInt(GsonHelper.getAsInt(section, "entry_jitter_ticks", 600), 0, 6000);
        int wakeLock = clampInt(GsonHelper.getAsInt(section, "wake_lock_ticks", 400), 0, 6000);

        EcosystemSpec.Shelter shelter = parseSleepShelter(
                section.has("shelter") ? GsonHelper.getAsJsonObject(section, "shelter") : null, fileId);

        Set<String> triggers = parseWakeTriggers(section, fileId);

        float playerRadius = clampFloat(GsonHelper.getAsFloat(section, "player_wake_radius", 3.0F), 0.0F, 32.0F);
        float fearRadius   = clampFloat(GsonHelper.getAsFloat(section, "fear_wake_radius", 10.0F), 0.0F, 32.0F);
        float noiseRadius  = clampFloat(GsonHelper.getAsFloat(section, "noise_wake_radius", 3.0F), 0.0F, 32.0F);
        float noiseMotion  = clampFloat(GsonHelper.getAsFloat(section, "noise_motion_threshold", 0.1F), 0.0F, 1.0F);

        String visual = GsonHelper.getAsString(section, "visual", EcosystemSpec.SleepCycle.VISUAL_AUTO);
        if (!EcosystemSpec.SleepCycle.VISUAL_AUTO.equals(visual) && !EcosystemSpec.SleepCycle.VISUAL_NONE.equals(visual)) {
            LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle.visual '{}' unknown, using 'auto'", fileId, visual);
            visual = EcosystemSpec.SleepCycle.VISUAL_AUTO;
        }

        Map<String, EcosystemSpec.SoundKind> sounds = parseSleepSounds(section, fileId);

        // Optional, clamp-don't-reject: a non-boolean value WARNs once and falls back to false.
        boolean useGameTimeWhenFixed = false;
        if (section.has("use_game_time_when_fixed")) {
            JsonElement el = section.get("use_game_time_when_fixed");
            if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isBoolean()) {
                useGameTimeWhenFixed = el.getAsBoolean();
            } else {
                LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle.use_game_time_when_fixed is not a boolean, using false",
                        fileId);
            }
        }

        LOGGER.debug("[BuildingBridges/Ecosystem] {}: sleep_cycle {} window(s), strategy={}, {} trigger(s), {} sound kind(s)",
                fileId, windows.size(), shelter.strategy, triggers.size(), sounds.size());

        return new EcosystemSpec.SleepCycle(pattern, windows, minRest, maxRest, jitter, wakeLock, shelter,
                triggers, playerRadius, fearRadius, noiseRadius, noiseMotion, visual, sounds, useGameTimeWhenFixed);
    }

    /**
     * Parses {@code sleep_cycle.shelter}. Absent object = {@code in_place} (never search);
     * present object without a strategy = {@code seek_then_fallback}. Unknown strategy throws.
     */
    @SuppressWarnings("removal")
    private static EcosystemSpec.Shelter parseSleepShelter(@Nullable JsonObject sh, ResourceLocation fileId) {
        if (sh == null) {
            return new EcosystemSpec.Shelter(EcosystemSpec.Shelter.STRATEGY_IN_PLACE, 10, 4, 200,
                    Set.of(), List.of(), true, EcosystemSpec.Shelter.WATER_LAND, false, 15);
        }

        String strategy = GsonHelper.getAsString(sh, "strategy", EcosystemSpec.Shelter.STRATEGY_SEEK_THEN_FALLBACK);
        if (!EcosystemSpec.Shelter.STRATEGY_REQUIRED.equals(strategy)
                && !EcosystemSpec.Shelter.STRATEGY_SEEK_THEN_FALLBACK.equals(strategy)
                && !EcosystemSpec.Shelter.STRATEGY_IN_PLACE.equals(strategy)) {
            throw new IllegalArgumentException("unknown shelter strategy '" + strategy + "'");
        }

        Set<Block> blocks = new HashSet<>();
        if (sh.has("blocks")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(sh, "blocks")) {
                ResourceLocation id = ResourceLocation.tryParse(el.getAsString());
                // Forge trap: BLOCKS.getValue(unknownId) returns AIR, so gate on containsKey first.
                if (id != null && ForgeRegistries.BLOCKS.containsKey(id)) {
                    Block block = ForgeRegistries.BLOCKS.getValue(id);
                    if (block != null) blocks.add(block);
                } else {
                    LOGGER.debug("[BuildingBridges/Ecosystem] sleep_cycle shelter block '{}' skipped (unknown or mod not loaded)",
                            el.getAsString());
                }
            }
        }

        List<TagKey<Block>> tags = new ArrayList<>();
        if (sh.has("tags")) {
            for (JsonElement el : GsonHelper.getAsJsonArray(sh, "tags")) {
                String raw = el.getAsString();
                if (raw.startsWith("#")) raw = raw.substring(1);
                ResourceLocation id = ResourceLocation.tryParse(raw);
                if (id != null) {
                    tags.add(TagKey.create(Registries.BLOCK, id));
                } else {
                    LOGGER.debug("[BuildingBridges/Ecosystem] sleep_cycle shelter tag '{}' skipped (malformed id)", raw);
                }
            }
        }

        return new EcosystemSpec.Shelter(strategy,
                clampInt(GsonHelper.getAsInt(sh, "radius", 10), 1, 24),
                clampInt(GsonHelper.getAsInt(sh, "vertical_radius", 4), 0, 8),
                clampInt(GsonHelper.getAsInt(sh, "timeout_ticks", 200), 20, 1200),
                blocks, tags,
                GsonHelper.getAsBoolean(sh, "require_ground", true),
                parseWaterMode(sh, GsonHelper.getAsBoolean(sh, "require_water", false), fileId),
                GsonHelper.getAsBoolean(sh, "require_cover", false),
                clampInt(GsonHelper.getAsInt(sh, "max_sky_light", 15), 0, 15));
    }

    /**
     * Optional {@code shelter.water_mode} ({@code land | water | either}). Absent = derived from the
     * legacy {@code require_water} boolean (true = water, false = land). Present and valid = wins over the
     * boolean. Wrong type or unknown value = derived value plus one WARN; the profile is never rejected.
     */
    private static String parseWaterMode(JsonObject sh, boolean requireWater, ResourceLocation fileId) {
        String derived = requireWater ? EcosystemSpec.Shelter.WATER_WATER : EcosystemSpec.Shelter.WATER_LAND;
        if (!sh.has("water_mode")) {
            return derived;
        }
        String raw = null;
        try {
            raw = GsonHelper.getAsString(sh, "water_mode");
        } catch (Exception ignored) {
            // wrong JSON type: handled below
        }
        if (raw != null) {
            if (EcosystemSpec.Shelter.WATER_LAND.equalsIgnoreCase(raw)) return EcosystemSpec.Shelter.WATER_LAND;
            if (EcosystemSpec.Shelter.WATER_WATER.equalsIgnoreCase(raw)) return EcosystemSpec.Shelter.WATER_WATER;
            if (EcosystemSpec.Shelter.WATER_EITHER.equalsIgnoreCase(raw)) return EcosystemSpec.Shelter.WATER_EITHER;
        }
        LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle.shelter.water_mode '{}' unknown (land|water|either), using '{}'",
                fileId, raw, derived);
        return derived;
    }

    /**
     * Wake triggers: omitted = the default list; unknown names are dropped (one WARN per file,
     * the rest of the list is kept); {@code schedule_end} and {@code damage} are always active.
     */
    private static Set<String> parseWakeTriggers(JsonObject section, ResourceLocation fileId) {
        Set<String> triggers = new LinkedHashSet<>();
        if (section.has("wake_triggers")) {
            List<String> unknown = new ArrayList<>();
            for (JsonElement el : GsonHelper.getAsJsonArray(section, "wake_triggers")) {
                String name = el.getAsString();
                if (EcosystemSpec.SleepCycle.ALLOWED_TRIGGERS.contains(name)) {
                    triggers.add(name);
                } else {
                    unknown.add(name);
                }
            }
            if (!unknown.isEmpty()) {
                LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle.wake_triggers: unknown name(s) {} dropped",
                        fileId, unknown);
            }
        } else {
            triggers.addAll(EcosystemSpec.SleepCycle.DEFAULT_TRIGGERS);
        }
        triggers.add(EcosystemSpec.SleepCycle.TRIGGER_SCHEDULE_END);
        triggers.add(EcosystemSpec.SleepCycle.TRIGGER_DAMAGE);
        return triggers;
    }

    /**
     * Parses the optional {@code sleep_cycle.sounds} block. Never rejects the profile: a
     * wrong-typed block, unknown kind or malformed kind entry is skipped (one WARN per file for
     * everything skipped) and the remaining kinds are kept.
     */
    private static Map<String, EcosystemSpec.SoundKind> parseSleepSounds(JsonObject section, ResourceLocation fileId) {
        if (!section.has("sounds")) return Map.of();
        Map<String, EcosystemSpec.SoundKind> out = new LinkedHashMap<>();
        List<String> skipped = new ArrayList<>();
        try {
            JsonObject sounds = GsonHelper.getAsJsonObject(section, "sounds");
            for (Map.Entry<String, JsonElement> e : sounds.entrySet()) {
                String kind = e.getKey();
                if (!EcosystemSpec.SleepCycle.ALLOWED_SOUND_KINDS.contains(kind)) {
                    skipped.add("unknown kind '" + kind + "'");
                    continue;
                }
                try {
                    out.put(kind, parseSoundKind(kind, GsonHelper.convertToJsonObject(e.getValue(), kind)));
                } catch (Exception ex) {
                    skipped.add("'" + kind + "' (" + ex.getMessage() + ")");
                }
            }
        } catch (Exception ex) {
            skipped.add("block unreadable (" + ex.getMessage() + ")");
        }
        if (!skipped.isEmpty()) {
            LOGGER.warn("[BuildingBridges/Ecosystem] {} — sleep_cycle.sounds: skipped {}", fileId, skipped);
        }
        return out;
    }

    /**
     * One sound kind. Interval: timer-driven kinds (breath, water_lap) default to 80..200 /
     * 50..120 and are always clamped to 20..1200 with max >= min; the other kinds keep {@code [0, 0]}
     * ("not timer-driven", the form sleep-sound-defaults.json uses) and clamp any non-zero value.
     */
    private static EcosystemSpec.SoundKind parseSoundKind(String kind, JsonObject obj) {
        boolean timerDriven = EcosystemSpec.SleepCycle.SOUND_BREATH.equals(kind)
                || EcosystemSpec.SleepCycle.SOUND_WATER_LAP.equals(kind);
        int min = EcosystemSpec.SleepCycle.SOUND_BREATH.equals(kind) ? 80
                : EcosystemSpec.SleepCycle.SOUND_WATER_LAP.equals(kind) ? 50 : 0;
        int max = EcosystemSpec.SleepCycle.SOUND_BREATH.equals(kind) ? 200
                : EcosystemSpec.SleepCycle.SOUND_WATER_LAP.equals(kind) ? 120 : 0;
        if (obj.has("interval")) {
            JsonArray arr =GsonHelper.getAsJsonArray(obj, "interval");
            if (arr.size() != 2) throw new IllegalArgumentException("interval needs exactly [min,max]");
            min = arr.get(0).getAsInt();
            max = arr.get(1).getAsInt();
        }
        if (!timerDriven && min <= 0 && max <= 0) {
            min = 0;
            max = 0;
        } else {
            min = clampInt(min, 20, 1200);
            max = clampInt(max, 20, 1200);
            if (max < min) max = min;
        }
        return new EcosystemSpec.SoundKind(min, max,
                clampFloat(GsonHelper.getAsFloat(obj, "volume", 1.0F), 0.0F, 2.0F),
                clampFloat(GsonHelper.getAsFloat(obj, "pitch", 1.0F), 0.5F, 1.5F),
                clampFloat(GsonHelper.getAsFloat(obj, "chance", 1.0F), 0.0F, 1.0F));
    }

    private static int clampInt(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private static float clampFloat(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    @SuppressWarnings("removal")
    private static Set<EntityType<?>> resolveTypes(JsonObject json, String key, ResourceLocation fileId) {
        if (!json.has(key)) return Set.of();
        Set<EntityType<?>> result = new HashSet<>();
        for (JsonElement el : json.getAsJsonArray(key)) {
            ResourceLocation id = new ResourceLocation(el.getAsString());
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.containsKey(id)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(id) : null;
            if (type != null) {
                result.add(type);
            } else {
                LOGGER.debug("[BuildingBridges/Ecosystem] {} — unknown entity type '{}' skipped (mod not loaded?)",
                        fileId, id);
            }
        }
        return result;
    }
}
