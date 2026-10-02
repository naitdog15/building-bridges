package com.temog.notminelegacy.buildingbridges.ecosystem;

import com.google.gson.Gson;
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
