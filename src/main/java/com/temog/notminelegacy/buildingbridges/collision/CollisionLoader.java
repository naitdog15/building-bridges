package com.temog.notminelegacy.buildingbridges.collision;

import com.temog.notminelegacy.buildingbridges.config.toggle.CollisionRegistryToggle;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads {@code data/<namespace>/collision/<name>.json} files and builds
 * {@link CollisionSpec} instances for all cross-mod mob collisions.
 *
 * <p>JSON format:
 * <pre>{@code
 * {
 *   "canonical":               "alexsmobs:rhinoceros",
 *   "suppressed":              "naturalist:rhinoceros",
 *   "suppress_natural_spawns": true,
 *   "inherit_loot_table":      "naturalist:entities/rhinoceros"
 * }
 * }</pre>
 *
 * <ul>
 *   <li>{@code inherit_loot_table} — optional; omit to skip drop forwarding.
 *   <li>Entity types from mods that are not loaded are silently skipped.
 *   <li>If canonical's mod is absent the whole spec is discarded.
 *   <li>If suppressed's mod is absent, drop forwarding is skipped but spawn
 *       suppression has nothing to suppress (also silently skipped).
 *   <li>{@code require_mods} (optional array of modIds) — if ANY listed mod is missing the
 *       whole spec is discarded. Use when a partial bridge would be worse than none
 *       (e.g. a {@code canonical_spawn_dimensions} whitelist naming a dimension that
 *       mod provides).
 *   <li>{@code replace_loot_table} / {@code replace_spawns} /
 *       {@code canonical_spawn_dimensions} — see {@link CollisionSpec} field docs.
 * </ul>
 *
 * <p>Two indexes are maintained for O(1) lookup in the event handlers:
 * <ul>
 *   <li>{@code canonicalIndex}  — keyed by canonical type; used in {@code LivingDropsEvent}
 *   <li>{@code suppressedIndex} — keyed by suppressed type; used in {@code MobSpawnEvent.FinalizeSpawn}
 * </ul>
 *
 * <p>Adding a new Tier 0/1 collision requires only a new JSON file — no Java code.
 * Extension fields ({@code mirror_advancements}, {@code sound_overrides}, {@code grafts},
 * {@code item_interactions}) are all optional — omitting them leaves the base behaviour intact.
 */
public final class CollisionLoader extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson   GSON   = new Gson();

    // Volatile swap — handlers always see a complete map, never a partially-built one.
    private static volatile Map<EntityType<?>, CollisionSpec> CANONICAL_INDEX  = Map.of();
    private static volatile Map<EntityType<?>, CollisionSpec> SUPPRESSED_INDEX = Map.of();

    public CollisionLoader() {
        super(GSON, "collision");
    }

    // ------------------------------------------------------------------ //
    //  Static API — called by CollisionBridgeHandler at event time        //
    // ------------------------------------------------------------------ //

    @Nullable
    public static CollisionSpec getByCanonical(EntityType<?> type) {
        if (!CollisionRegistryToggle.onMirrored()) return null;
        return CANONICAL_INDEX.get(type);
    }

    @Nullable
    public static CollisionSpec getBySuppressed(EntityType<?> type) {
        if (!CollisionRegistryToggle.onMirrored()) return null;
        return SUPPRESSED_INDEX.get(type);
    }

    // ------------------------------------------------------------------ //
    //  Reload                                                              //
    // ------------------------------------------------------------------ //

    @Override
    @SuppressWarnings("removal")
    protected void apply(Map<ResourceLocation, JsonElement> data,
                         ResourceManager manager,
                         ProfilerFiller profiler) {

        Map<EntityType<?>, CollisionSpec> canonical  = new HashMap<>();
        Map<EntityType<?>, CollisionSpec> suppressed = new HashMap<>();

        for (Map.Entry<ResourceLocation, JsonElement> entry : data.entrySet()) {
            ResourceLocation fileId = entry.getKey();
            try {
                JsonObject json = entry.getValue().getAsJsonObject();

                // require_mods: every listed modId must be loaded or the spec is discarded.
                // This is the explicit gate for bridges that only make sense with BOTH mods
                // present (e.g. deer: restricting naturalist:deer to the Twilight Forest
                // dimension would leave no deer anywhere if TF itself were missing).
                if (json.has("require_mods")) {
                    boolean allLoaded = true;
                    for (JsonElement el : json.getAsJsonArray("require_mods")) {
                        if (!ModList.get().isLoaded(el.getAsString())) {
                            allLoaded = false;
                            LOGGER.debug("[BuildingBridges/Collision] {} — required mod '{}' not loaded, discarding spec",
                                    fileId, el.getAsString());
                            break;
                        }
                    }
                    if (!allLoaded) continue;
                }

                EntityType<?> canonicalType = resolveType(
                        GsonHelper.getAsString(json, "canonical"), fileId, "canonical");
                if (canonicalType == null) continue; // canonical mod not loaded — skip entire spec

                EntityType<?> suppressedType = json.has("suppressed")
                        ? resolveType(GsonHelper.getAsString(json, "suppressed"), fileId, "suppressed")
                        : null;

                ResourceLocation lootTable = json.has("inherit_loot_table")
                        ? new ResourceLocation(GsonHelper.getAsString(json, "inherit_loot_table"))
                        : null;

                boolean suppressSpawns   = GsonHelper.getAsBoolean(json, "suppress_natural_spawns", false);
                boolean replaceLootTable = GsonHelper.getAsBoolean(json, "replace_loot_table", false);
                boolean replaceSpawns    = GsonHelper.getAsBoolean(json, "replace_spawns", false);

                Set<ResourceLocation> canonicalSpawnDimensions = null;
                if (json.has("canonical_spawn_dimensions")) {
                    canonicalSpawnDimensions = new LinkedHashSet<>();
                    for (JsonElement el : json.getAsJsonArray("canonical_spawn_dimensions")) {
                        canonicalSpawnDimensions.add(new ResourceLocation(el.getAsString()));
                    }
                    canonicalSpawnDimensions = Set.copyOf(canonicalSpawnDimensions);
                }

                // ── Extension fields (all optional) ──────────────────────────

                // mirror_advancements: accepts both string shorthand and object form
                //   string → { id: that string, trigger: "kill" }
                //   object → { "id": "...", "trigger": "kill"|"tame"|"breed" }
                List<CollisionSpec.MirrorAdvancement> mirrorAdvancements = null;
                if (json.has("mirror_advancements")) {
                    mirrorAdvancements = new ArrayList<>();
                    for (JsonElement el : json.getAsJsonArray("mirror_advancements")) {
                        if (el.isJsonPrimitive()) {
                            mirrorAdvancements.add(new CollisionSpec.MirrorAdvancement(
                                new ResourceLocation(el.getAsString()),
                                CollisionSpec.MirrorAdvancement.TRIGGER_KILL
                            ));
                        } else {
                            JsonObject ma = el.getAsJsonObject();
                            mirrorAdvancements.add(new CollisionSpec.MirrorAdvancement(
                                new ResourceLocation(GsonHelper.getAsString(ma, "id")),
                                GsonHelper.getAsString(ma, "trigger", CollisionSpec.MirrorAdvancement.TRIGGER_KILL)
                            ));
                        }
                    }
                    mirrorAdvancements = List.copyOf(mirrorAdvancements);
                }

                Map<String, ResourceLocation> soundOverrides = null;
                if (json.has("sound_overrides")) {
                    soundOverrides = new LinkedHashMap<>();
                    for (Map.Entry<String, JsonElement> so : json.getAsJsonObject("sound_overrides").entrySet()) {
                        soundOverrides.put(so.getKey(), new ResourceLocation(so.getValue().getAsString()));
                    }
                    soundOverrides = Map.copyOf(soundOverrides);
                }

                List<CollisionSpec.GraftEntry> grafts = null;
                if (json.has("grafts")) {
                    grafts = new ArrayList<>();
                    for (JsonElement el : json.getAsJsonArray("grafts")) {
                        JsonObject g = el.getAsJsonObject();
                        grafts.add(new CollisionSpec.GraftEntry(
                            GsonHelper.getAsString(g, "feature"),
                            GsonHelper.getAsString(g, "from"),
                            GsonHelper.getAsString(g, "to"),
                            GsonHelper.getAsString(g, "impl", "")
                        ));
                    }
                    grafts = List.copyOf(grafts);
                }

                List<CollisionSpec.ItemInteractionEntry> itemInteractions = null;
                if (json.has("item_interactions")) {
                    itemInteractions = new ArrayList<>();
                    for (JsonElement el : json.getAsJsonArray("item_interactions")) {
                        JsonObject ii = el.getAsJsonObject();
                        itemInteractions.add(new CollisionSpec.ItemInteractionEntry(
                            GsonHelper.getAsString(ii, "item"),
                            GsonHelper.getAsString(ii, "interaction"),
                            GsonHelper.getAsString(ii, "note", "")
                        ));
                    }
                    itemInteractions = List.copyOf(itemInteractions);
                }

                CollisionSpec spec = new CollisionSpec(
                    canonicalType, suppressedType, lootTable, suppressSpawns,
                    replaceLootTable, replaceSpawns, canonicalSpawnDimensions,
                    mirrorAdvancements, soundOverrides, grafts, itemInteractions
                );
                canonical.put(canonicalType, spec);
                if (suppressedType != null) suppressed.put(suppressedType, spec);

                LOGGER.debug("[BuildingBridges/Collision] {}: canonical={}, suppressed={}, inheritLoot={}, suppressSpawns={}",
                        fileId,
                        ForgeRegistries.ENTITY_TYPES.getKey(canonicalType),
                        suppressedType != null ? ForgeRegistries.ENTITY_TYPES.getKey(suppressedType) : "none",
                        lootTable, suppressSpawns);

            } catch (Exception e) {
                LOGGER.error("[BuildingBridges/Collision] Failed to load '{}': {}", fileId, e.getMessage());
            }
        }

        CANONICAL_INDEX  = Map.copyOf(canonical);
        SUPPRESSED_INDEX = Map.copyOf(suppressed);
        LOGGER.info("[BuildingBridges/Collision] Loaded {} collision spec(s)", canonical.size());
    }

    @SuppressWarnings("removal")
    @Nullable
    private static EntityType<?> resolveType(String id, ResourceLocation fileId, String field) {
        ResourceLocation rl = new ResourceLocation(id);
        // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
        // not null, so a null check alone is dead; containsKey gates ids from absent mods.
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.containsKey(rl)
                ? ForgeRegistries.ENTITY_TYPES.getValue(rl) : null;
        if (type == null) {
            LOGGER.debug("[BuildingBridges/Collision] {} — '{}' entity '{}' not found (mod not loaded?), skipping",
                    fileId, field, id);
        }
        return type;
    }
}
