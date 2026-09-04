package com.temog.notminelegacy.buildingbridges.spawn;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Set;

/**
 * Immutable, fully-parsed {@code data/buildingbridges/spawn/<name>.json} spec.
 *
 * <p>Built exclusively by {@link SpawnLoader#apply}; every field is resolved (ids -&gt; registry
 * objects, biome/dimension selectors -&gt; precompiled node trees) once at datapack-reload time,
 * so nothing downstream re-parses a string or walks JSON. The one deliberate exception is
 * {@link #entityTag}, which is stored as an <em>unresolved</em> {@link TagKey} — tags are not
 * bound while a reload listener's {@code apply()} runs (SPEC.md section 0.2), so membership can
 * only be tested later: from {@code BuildingBridgesSpawnBiomeModifier.modify} (after
 * {@code updateRegistryTags}) or from the runtime guard (after {@code TagsUpdatedEvent}).
 *
 * <p>See SPEC.md section 2 for the full JSON schema this mirrors and section 3.1 for this
 * class's exact shape.
 */
public final class SpawnSpec {

    private final ResourceLocation fileId;
    private final String feature;
    private final int priority;
    private final Set<EntityType<?>> entityIds;
    @Nullable private final TagKey<EntityType<?>> entityTag;
    @Nullable private final BiomeSelector biomes;
    private final DimensionSelector dimensions;
    private final Set<MobSpawnType> spawnReasons;
    private final List<SpawnOperation> operations;
    @Nullable private final String declarativeGate;
    @Nullable private final String runtimeGate;

    public SpawnSpec(ResourceLocation fileId, String feature, int priority,
                      Set<EntityType<?>> entityIds, @Nullable TagKey<EntityType<?>> entityTag,
                      @Nullable BiomeSelector biomes, DimensionSelector dimensions,
                      Set<MobSpawnType> spawnReasons, List<SpawnOperation> operations,
                      @Nullable String declarativeGate, @Nullable String runtimeGate) {
        this.fileId          = fileId;
        this.feature         = feature;
        this.priority        = priority;
        this.entityIds       = Set.copyOf(entityIds);
        this.entityTag       = entityTag;
        this.biomes          = biomes;
        this.dimensions      = dimensions;
        this.spawnReasons    = Set.copyOf(spawnReasons);
        this.operations      = List.copyOf(operations);
        this.declarativeGate = declarativeGate;
        this.runtimeGate     = runtimeGate;
    }

    /**
     * Optional {@link SpawnConfigGates} name gating only this spec's DECLARATIVE half, or null.
     * Evaluated when the declarative view is built, so closing it drops the spec from biome
     * modification while leaving any runtime lock/deny it carries fully live.
     */
    @Nullable public String declarativeGate() { return declarativeGate; }

    /**
     * Optional {@link SpawnConfigGates} name gating only this spec's RUNTIME half, or null.
     * Evaluated when the runtime index is built, so closing it removes the spec's lock/deny rules
     * while leaving its already-baked biome edits alone (those need a world reload to undo).
     */
    @Nullable public String runtimeGate() { return runtimeGate; }

    public ResourceLocation fileId() { return fileId; }
    public String feature()          { return feature; }
    public int priority()            { return priority; }

    /** True if this entity type is selected: a set hit, or a tag hit (tag tested at call time). */
    public boolean selectsEntity(EntityType<?> type) {
        if (entityIds.contains(type)) return true;
        return entityTag != null && type.builtInRegistryHolder().is(entityTag);
    }

    /** Pre-resolved ids only; empty when the spec is purely tag-driven. */
    public Set<EntityType<?>> resolvedEntities()       { return entityIds; }
    @Nullable public TagKey<EntityType<?>> entityTag() { return entityTag; }

    @Nullable public BiomeSelector biomes()  { return biomes; }
    public DimensionSelector dimensions()    { return dimensions; }
    public Set<MobSpawnType> spawnReasons()  { return spawnReasons; }
    public List<SpawnOperation> operations() { return operations; }

    /** Any op whose layer is DECLARATIVE or BOTH — lets the modifier skip specs it need not visit. */
    public boolean hasDeclarativeWork() {
        for (SpawnOperation op : operations) {
            SpawnOperation.Layer l = op.layer();
            if (l == SpawnOperation.Layer.DECLARATIVE || l == SpawnOperation.Layer.BOTH) return true;
        }
        return false;
    }

    /** Any op whose layer is RUNTIME or BOTH (lock, deny) — used to arm the runtime guard. */
    public boolean hasRuntimeWork() {
        for (SpawnOperation op : operations) {
            SpawnOperation.Layer l = op.layer();
            if (l == SpawnOperation.Layer.RUNTIME || l == SpawnOperation.Layer.BOTH) return true;
        }
        return false;
    }

    /** "world-load" | "live" | "mixed" — reported by the diagnostic (SPEC.md section 3.3.3 step 5). */
    public String reloadScope() {
        boolean decl    = hasDeclarativeWork();
        boolean runtime = hasRuntimeWork();
        if (decl && runtime) return "mixed";
        return decl ? "world-load" : "live";
    }

    // ------------------------------------------------------------------ //
    //  Biome selector — a 1:1 mirror of Forge's HolderSet composite       //
    //  grammar (forge:any / forge:and / forge:or / forge:not), precompiled //
    //  once at load into small immutable nodes. See SPEC.md section 2.4.  //
    // ------------------------------------------------------------------ //

    /** Immutable, precompiled biome-selector node. Mirrors Forge HolderSet composites 1:1. */
    public sealed interface BiomeSelector
            permits BiomeSelector.Id, BiomeSelector.Tag, BiomeSelector.Any,
                    BiomeSelector.And, BiomeSelector.Or, BiomeSelector.Not {

        boolean matches(Holder<Biome> biome);

        /**
         * A single biome id, compared against the holder's own registry key. An unregistered
         * (direct-value) holder never matches — there is no key to compare against.
         */
        record Id(ResourceLocation id) implements BiomeSelector {
            @Override
            public boolean matches(Holder<Biome> biome) {
                return biome.unwrapKey().map(key -> key.location().equals(id)).orElse(false);
            }
        }

        /** Membership in a biome tag. */
        record Tag(TagKey<Biome> tag) implements BiomeSelector {
            @Override
            public boolean matches(Holder<Biome> biome) { return biome.is(tag); }
        }

        /** Every biome in the registry. */
        record Any() implements BiomeSelector {
            @Override
            public boolean matches(Holder<Biome> biome) { return true; }
        }

        /** Intersection. */
        record And(List<BiomeSelector> values) implements BiomeSelector {
            public And { values = List.copyOf(values); }

            @Override
            public boolean matches(Holder<Biome> biome) {
                for (BiomeSelector v : values) if (!v.matches(biome)) return false;
                return true;
            }
        }

        /** Union. A bare JSON array decodes to this — matches vanilla HolderSet list semantics. */
        record Or(List<BiomeSelector> values) implements BiomeSelector {
            public Or { values = List.copyOf(values); }

            @Override
            public boolean matches(Holder<Biome> biome) {
                for (BiomeSelector v : values) if (v.matches(biome)) return true;
                return false;
            }
        }

        /** Registry minus the wrapped set. */
        record Not(BiomeSelector value) implements BiomeSelector {
            @Override
            public boolean matches(Holder<Biome> biome) { return !value.matches(biome); }
        }
    }

    // ------------------------------------------------------------------ //
    //  Dimension selector — the axis biome data structurally cannot        //
    //  express. Runtime-only; ignored by the declarative layer. SPEC 2.5. //
    // ------------------------------------------------------------------ //

    /** allow/deny over interned dimension keys. deny wins. Both empty == permit all. */
    public record DimensionSelector(Set<ResourceKey<Level>> allow, Set<ResourceKey<Level>> deny) {

        public static final DimensionSelector ANY = new DimensionSelector(Set.of(), Set.of());

        public DimensionSelector {
            allow = Set.copyOf(allow);
            deny  = Set.copyOf(deny);
        }

        public boolean permits(ResourceKey<Level> dim) {
            if (deny.contains(dim)) return false;
            return allow.isEmpty() || allow.contains(dim);
        }

        /** true when both sets are empty — lets the guard skip the dimension check entirely. */
        public boolean isAny() { return allow.isEmpty() && deny.isEmpty(); }
    }
}
