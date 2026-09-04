package com.temog.notminelegacy.buildingbridges.spawn;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.temog.notminelegacy.buildingbridges.config.SpawnFrameworkConfig;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo.BiomeInfo;
import net.minecraftforge.common.world.MobSpawnSettingsBuilder;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.ITagManager;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.List;
import java.util.ListIterator;
import java.util.Set;

/**
 * The declarative layer's one Forge {@link BiomeModifier}: a zero-field unit codec,
 * {@code buildingbridges:spawn_specs}, whose entire behaviour is Java reading
 * {@link SpawnLoader}'s published {@link SpawnLoader#declarativeSpecs()} list. See SPEC.md
 * section 3.3 for the design (why a custom modifier beats generated stock JSON or a mixin) and
 * section 0.2 for why reading a reload listener's published map from here is safe: by the time
 * {@code runModifiers} calls {@link #modify}, both {@code SpawnLoader.apply()} (reload step 2)
 * and {@code updateRegistryTags} (step 3) have already completed for this world load, so the
 * spec list is fully populated <em>and</em> every {@link TagKey} — entity or biome — is safe to
 * dereference here, unlike inside {@code SpawnLoader.apply()} itself (SPEC.md section 0.2).
 *
 * <p>One modifier instance serves every spec: {@code runModifiers} calls {@link #modify} once
 * per biome per {@link BiomeModifier.Phase}, and this class fans that single call out across
 * every surviving declarative spec whose selector matches (or, for {@code lock}, does not
 * match) the biome in hand — not once per spec per phase (SPEC.md section 3.3.2).
 */
public final class BuildingBridgesSpawnBiomeModifier implements BiomeModifier {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final BuildingBridgesSpawnBiomeModifier INSTANCE = new BuildingBridgesSpawnBiomeModifier();
    public static final Codec<BuildingBridgesSpawnBiomeModifier> CODEC = Codec.unit(INSTANCE);

    private BuildingBridgesSpawnBiomeModifier() {}

    /**
     * Registers {@link #CODEC} as {@code buildingbridges:spawn_specs}. Does NOT register the
     * {@code DeferredRegister} itself against the mod event bus — that call is BP-7's line in
     * {@code BuildingBridges.java}, alongside the other five {@code DeferredRegister}s.
     */
    public static void bootstrap(DeferredRegister<Codec<? extends BiomeModifier>> registry) {
        registry.register("spawn_specs", () -> CODEC);
    }

    @Override
    public Codec<? extends BiomeModifier> codec() {
        return CODEC;
    }

    @Override
    public void modify(Holder<Biome> biome, Phase phase, BiomeInfo.Builder builder) {
        // The framework only ever acts in ADD/REMOVE/MODIFY — SpawnOperation.phase() never
        // returns BEFORE_EVERYTHING or AFTER_EVERYTHING (SPEC.md section 3.3.4 step 1).
        if (phase == Phase.BEFORE_EVERYTHING || phase == Phase.AFTER_EVERYTHING) return;

        // UNCONDITIONAL, and the first statement of the ADD/REMOVE/MODIFY path — before the
        // empty-declarativeSpecs() early return just below. markBaked() is idempotent per
        // server (one volatile boolean read after the first call), but it MUST be reached even
        // when there is no declarative work to do: a world that starts with zero declarative
        // specs would otherwise never stamp a baked hash, and the SpawnLoader drift WARN could
        // never arm on the very world where the first spec is added by a later /reload
        // (SPEC.md section 3.3.3 step 2 / section 3.3.4 step 2). Reordering this past the
        // early return silently defeats that diagnostic — do not move it.
        SpawnLoader.markBaked();

        List<SpawnSpec> specs = SpawnLoader.declarativeSpecs(); // pre-sorted; declarative work only
        if (specs.isEmpty()) return;

        // Computed once per modify() call (i.e. once per biome per phase), not per spec/op:
        // runModifiers visits every biome in the registry, so every log ARGUMENT built below —
        // EntityType.getKey(...), the biome id, a Weight unboxed to int — is real work, even
        // though SLF4J itself would already skip the final template substitution when DEBUG is
        // disabled. Gating on this single boolean is what keeps that argument construction from
        // happening at all on an ordinary (non-debug, non-verbose) world load (SPEC.md section
        // 3.3.4 step 8). VERBOSE_MODIFIER_LOGGING follows the BUILDER/SPEC + FIELD.get()-at-use
        // shape every other config class in this package uses (NekomasBackportConfig, CrowConfig,
        // ...) — see SpawnFrameworkConfig (BP-4).
        boolean verbose = LOGGER.isDebugEnabled() && SpawnFrameworkConfig.VERBOSE_MODIFIER_LOGGING.get();

        for (SpawnSpec spec : specs) {
            // Evaluated once per spec per call, then reused for every operation of that spec
            // belonging to this phase (SPEC.md section 3.3.4 step 4). Omitting `biomes` means
            // "all biomes" (SPEC.md section 2.4), so a null selector matches unconditionally.
            boolean biomeMatches = spec.biomes() == null || spec.biomes().matches(biome);

            for (SpawnOperation op : spec.operations()) {
                if (op.phase() != phase) continue; // Deny (phase()==null) is filtered out here too.

                // `lock`'s declarative half is the one inversion in the framework: it strips
                // spawn entries from every biome the selector does NOT match — the "negative
                // space" a stock forge:remove_spawns modifier would need enumerated positively
                // (SPEC.md section 2.6.1). Every other REMOVE-phase op (plain `remove`) acts on
                // a positive match exactly like ADD/MODIFY ops do.
                boolean actHere = (op instanceof SpawnOperation.Lock) ? !biomeMatches : biomeMatches;
                if (!actHere) continue;

                applyOperation(spec, op, biome, builder.getMobSpawnSettings(), verbose);
            }
        }
    }

    // ------------------------------------------------------------------ //
    //  Per-operation application — SPEC.md section 2.6                    //
    // ------------------------------------------------------------------ //

    private static void applyOperation(SpawnSpec spec, SpawnOperation op, Holder<Biome> biome,
                                        MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        if (op instanceof SpawnOperation.Add add) {
            applyAdd(spec, add, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.Remove) {
            applyRemove(spec, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.Lock) {
            // Same "remove everywhere the selected entities appear" scan as plain `remove` —
            // the caller in modify() has already restricted this call to biomes the selector
            // does NOT match, so reusing applyRemove here is correct, not a shortcut.
            applyRemove(spec, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.SetWeight setWeight) {
            applySetWeight(spec, setWeight, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.ScaleWeight scaleWeight) {
            applyScaleWeight(spec, scaleWeight, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.SetCount setCount) {
            applySetCount(spec, setCount, biome, mobSettings);
        } else if (op instanceof SpawnOperation.SetSpawnCost setSpawnCost) {
            applySetSpawnCost(spec, setSpawnCost, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.ClearSpawnCost) {
            applyClearSpawnCost(spec, biome, mobSettings, verbose);
        } else if (op instanceof SpawnOperation.SetCreatureProbability setProbability) {
            applySetCreatureProbability(spec, setProbability, biome, mobSettings, verbose);
        }
        // SpawnOperation.Deny is never reached here: its phase() is null, so `op.phase() !=
        // phase` in modify() has already filtered it out for every declarative phase.
    }

    /** Pure append — matches {@code forge:add_spawns} exactly, including its lack of dedup. */
    private static void applyAdd(SpawnSpec spec, SpawnOperation.Add add, Holder<Biome> biome,
                                  MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (EntityType<?> type : resolveSelectedEntities(spec)) {
            mobSettings.getSpawner(add.category())
                    .add(new MobSpawnSettings.SpawnerData(type, add.weight(), add.minCount(), add.maxCount()));
            if (verbose) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — add {} to {} in {} (weight={}, count={}-{})",
                        spec.feature(), EntityType.getKey(type), add.category(), biomeId(biome),
                        add.weight(), add.minCount(), add.maxCount());
            }
        }
    }

    /**
     * Removes every {@code SpawnerData} for the selected entities, scanning every
     * {@link MobCategory} bucket — matches {@code forge:remove_spawns} exactly. Shared by both
     * the plain {@code remove} op and {@code lock}'s declarative half.
     */
    private static void applyRemove(SpawnSpec spec, Holder<Biome> biome,
                                     MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (MobCategory category : MobCategory.values()) {
            ListIterator<MobSpawnSettings.SpawnerData> it = mobSettings.getSpawner(category).listIterator();
            while (it.hasNext()) {
                MobSpawnSettings.SpawnerData data = it.next();
                if (!spec.selectsEntity(data.type)) continue;
                it.remove();
                if (verbose) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — removed {} from {} in {}",
                            spec.feature(), EntityType.getKey(data.type), category, biomeId(biome));
                }
            }
        }
    }

    /** Replaces the weight of every matching {@code SpawnerData}, across every category. */
    private static void applySetWeight(SpawnSpec spec, SpawnOperation.SetWeight op, Holder<Biome> biome,
                                        MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (MobCategory category : MobCategory.values()) {
            List<MobSpawnSettings.SpawnerData> list = mobSettings.getSpawner(category);
            for (int i = 0; i < list.size(); i++) {
                MobSpawnSettings.SpawnerData data = list.get(i);
                if (!spec.selectsEntity(data.type)) continue;
                int oldWeight = data.getWeight().asInt();
                // SpawnerData is immutable — replace the element, never mutate it in place.
                list.set(i, new MobSpawnSettings.SpawnerData(data.type, op.weight(), data.minCount, data.maxCount));
                if (verbose) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — set_weight for {} in {} ({}): {} -> {}",
                            spec.feature(), EntityType.getKey(data.type), biomeId(biome),
                            category, oldWeight, op.weight());
                }
            }
        }
    }

    /**
     * Multiplies the matching weight by {@code factor}, rounds half-up ({@link Math#round}
     * already rounds half-up for positive inputs, which weight and factor always are), clamps
     * to {@code [minWeight, maxWeight]}. A clamped result of 0 (only reachable with
     * {@code minWeight: 0}) removes the entry instead of constructing an invalid
     * {@code SpawnerData} — {@code Weight} rejects negatives and a zero-weight entry is dead
     * data (SPEC.md section 2.6).
     */
    private static void applyScaleWeight(SpawnSpec spec, SpawnOperation.ScaleWeight op, Holder<Biome> biome,
                                          MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (MobCategory category : MobCategory.values()) {
            ListIterator<MobSpawnSettings.SpawnerData> it = mobSettings.getSpawner(category).listIterator();
            while (it.hasNext()) {
                MobSpawnSettings.SpawnerData data = it.next();
                if (!spec.selectsEntity(data.type)) continue;

                int oldWeight = data.getWeight().asInt();
                long scaled = Math.round(oldWeight * op.factor());
                int clamped = (int) Math.max(op.minWeight(), Math.min(op.maxWeight(), scaled));

                if (clamped <= 0) {
                    it.remove();
                    if (verbose) {
                        LOGGER.debug("[BuildingBridges/Spawn] {} — scale_weight x{} for {} in {} ({}): {} -> 0, removed",
                                spec.feature(), op.factor(), EntityType.getKey(data.type), biomeId(biome), category, oldWeight);
                    }
                } else {
                    it.set(new MobSpawnSettings.SpawnerData(data.type, clamped, data.minCount, data.maxCount));
                    if (verbose) {
                        LOGGER.debug("[BuildingBridges/Spawn] {} — scale_weight x{} for {} in {} ({}): {} -> {}",
                                spec.feature(), op.factor(), EntityType.getKey(data.type), biomeId(biome), category, oldWeight, clamped);
                    }
                }
            }
        }
    }

    /**
     * Herd/pack size. Delegates the actual conflict resolution to
     * {@link SpawnOperation.SetCount#resolve}, which is self-logging (SPEC.md section 2.6.2) —
     * this method never duplicates that logging, {@code verbose} or otherwise, and a
     * {@code null} result means the operation contradicted itself and must be skipped, leaving
     * the baseline {@code SpawnerData} untouched.
     */
    private static void applySetCount(SpawnSpec spec, SpawnOperation.SetCount op, Holder<Biome> biome,
                                       MobSpawnSettingsBuilder mobSettings) {
        for (MobCategory category : MobCategory.values()) {
            List<MobSpawnSettings.SpawnerData> list = mobSettings.getSpawner(category);
            for (int i = 0; i < list.size(); i++) {
                MobSpawnSettings.SpawnerData data = list.get(i);
                if (!spec.selectsEntity(data.type)) continue;

                String context = spec.feature() + " " + EntityType.getKey(data.type) + "@" + biomeId(biome);
                SpawnOperation.SetCount.Resolved resolved = op.resolve(data.minCount, data.maxCount, context);
                if (resolved == null) continue; // self-contradiction — resolve() already logged ERROR

                list.set(i, new MobSpawnSettings.SpawnerData(
                        data.type, data.getWeight().asInt(), resolved.minCount(), resolved.maxCount()));
            }
        }
    }

    /**
     * {@code builder.getMobSpawnSettings().addMobCharge(type, charge, energyBudget)} — note the
     * argument order is TRANSPOSED against this operation's own {@code (energyBudget, charge)}
     * field order, and against the {@code MobSpawnSettings.MobSpawnCost(energyBudget, charge)}
     * record {@code addMobCharge} constructs internally (SPEC.md section 0.3). Do not "fix" this
     * call to read {@code (energyBudget, charge)} — that would silently swap the two values.
     */
    private static void applySetSpawnCost(SpawnSpec spec, SpawnOperation.SetSpawnCost op, Holder<Biome> biome,
                                           MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (EntityType<?> type : resolveSelectedEntities(spec)) {
            mobSettings.addMobCharge(type, op.charge(), op.energyBudget()); // transposed — see above
            if (verbose) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — set_spawn_cost {} in {} (energy_budget={}, charge={})",
                        spec.feature(), EntityType.getKey(type), biomeId(biome), op.energyBudget(), op.charge());
            }
        }
    }

    /**
     * {@link MobSpawnSettingsBuilder} exposes no method to remove a cost entry outright — only
     * {@code addMobCharge} (overwrite) and read-back accessors. Overwriting with
     * {@code (charge=0, energyBudget=0)} is the true behavioural equivalent of "no cost entry",
     * not an approximation: {@code PotentialCalculator.getPotentialEnergyChange} short-circuits
     * to {@code 0.0} whenever {@code charge == 0.0} (it never even reads accumulated potential),
     * so {@code NaturalSpawner}'s downstream check collapses to {@code 0.0 <= 0.0} — always
     * true — and {@code PotentialCalculator.addCharge}'s own {@code charge == 0.0} guard means
     * this entry never contributes to any OTHER entity's potential either. Argument order is
     * transposed exactly as in {@link #applySetSpawnCost}.
     */
    private static void applyClearSpawnCost(SpawnSpec spec, Holder<Biome> biome,
                                             MobSpawnSettingsBuilder mobSettings, boolean verbose) {
        for (EntityType<?> type : resolveSelectedEntities(spec)) {
            mobSettings.addMobCharge(type, 0.0, 0.0);
            if (verbose) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — cleared spawn cost for {} in {}",
                        spec.feature(), EntityType.getKey(type), biomeId(biome));
            }
        }
    }

    /** Biome-wide {@code creatureGenerationProbability} — ignores {@code entities} entirely. */
    private static void applySetCreatureProbability(SpawnSpec spec, SpawnOperation.SetCreatureProbability op,
                                                      Holder<Biome> biome, MobSpawnSettingsBuilder mobSettings,
                                                      boolean verbose) {
        mobSettings.creatureGenerationProbability(op.probability());
        if (verbose) {
            LOGGER.debug("[BuildingBridges/Spawn] {} — set_creature_probability {} in {} (biome-wide, ignores entities)",
                    spec.feature(), op.probability(), biomeId(biome));
        }
    }

    // ------------------------------------------------------------------ //
    //  Shared helpers                                                      //
    // ------------------------------------------------------------------ //

    /**
     * Enumerates the concrete entity types a spec's {@code entities} selector names, for ops
     * (add / set_spawn_cost / clear_spawn_cost) that target "the selected entities" directly
     * rather than scanning existing {@code SpawnerData} entries via
     * {@link SpawnSpec#selectsEntity}. Resolving {@link SpawnSpec#entityTag()}'s membership is
     * legal here — modify() runs only after {@code updateRegistryTags} binds tags (SPEC.md
     * section 0.2 / 3.3.4 step 6) — but must never be called from {@code SpawnLoader.apply()}.
     */
    private static Set<EntityType<?>> resolveSelectedEntities(SpawnSpec spec) {
        TagKey<EntityType<?>> tag = spec.entityTag();
        if (tag == null) return spec.resolvedEntities();

        Set<EntityType<?>> result = new HashSet<>(spec.resolvedEntities());
        ITagManager<EntityType<?>> tagManager = ForgeRegistries.ENTITY_TYPES.tags();
        if (tagManager != null) { // IForgeRegistry#tags() is @Nullable before registries are frozen
            for (EntityType<?> type : tagManager.getTag(tag)) result.add(type);
        }
        return result;
    }

    /** Used only inside {@code if (verbose)} blocks — never built when logging is skipped. */
    private static String biomeId(Holder<Biome> biome) {
        return biome.unwrapKey().map(key -> key.location().toString()).orElse("<unregistered>");
    }
}
