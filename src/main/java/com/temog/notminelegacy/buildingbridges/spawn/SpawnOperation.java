package com.temog.notminelegacy.buildingbridges.spawn;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.world.BiomeModifier;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * One {@code operations[]} entry from a spawn spec — SPEC.md sections 2.6 and 3.2.
 *
 * <p>Every non-{@code lock}/{@code deny} op belongs to exactly one {@link BiomeModifier.Phase}
 * and is applied by {@code BuildingBridgesSpawnBiomeModifier} in that phase; {@link Lock} spans
 * both the declarative {@code REMOVE} phase and the runtime guard, and {@link Deny} is
 * runtime-only ({@link #phase} is {@code null}).
 */
public sealed interface SpawnOperation {

    Logger LOGGER = LogUtils.getLogger();

    Layer layer();

    /** Phase this op acts in; {@code null} for RUNTIME-only ops ({@link Deny}). */
    @Nullable BiomeModifier.Phase phase();

    /** Appends a new {@code SpawnerData}. Pure append — matches {@code forge:add_spawns} exactly. */
    record Add(MobCategory category, int weight, int minCount, int maxCount) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.ADD; }
    }

    /** Removes every {@code SpawnerData} for the selected entities, scanning every category. */
    record Remove() implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.REMOVE; }
    }

    /** Replaces the weight of every matching {@code SpawnerData}. */
    record SetWeight(int weight) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }
    }

    /**
     * Multiplies the matching weight by {@code factor}, rounds half-up, clamps to
     * {@code [minWeight, maxWeight]}. A result of 0 (only reachable with {@code minWeight: 0})
     * removes the entry — {@code Weight} rejects negatives and a zero-weight entry is dead data.
     */
    record ScaleWeight(double factor, int minWeight, int maxWeight) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }
    }

    /**
     * Herd/pack size. The parser guarantees at least one of {@code minCount}/{@code maxCount} is
     * non-null (the JSON schema requires it). See {@link #resolve} for the exact conflict rule
     * this operation applies against an existing {@code SpawnerData}'s counts.
     */
    record SetCount(@Nullable Integer minCount, @Nullable Integer maxCount) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }

        /**
         * SPEC.md section 2.6.2 — "supplied-wins, preserved-yields". Resolves this operation
         * against one {@code SpawnerData}'s existing {@code (baselineMin, baselineMax)}. The
         * naive "always raise max to min" rule is asymmetric and silently discards an author's
         * explicit input; this one never does.
         *
         * <ul>
         *   <li>Both fields supplied: validated HERE, at resolve time. If {@code minCount >
         *       maxCount} the author has contradicted themselves in one operation — logged at
         *       ERROR naming both values, and {@code null} is returned so the caller leaves the
         *       baseline untouched. A self-contradiction is never repaired.
         *   <li>Only {@code maxCount} supplied: {@code maxCount} is authoritative; the existing
         *       min is preserved unless it now exceeds the new max, in which case it is lowered
         *       to the new max.
         *   <li>Only {@code minCount} supplied: symmetric — {@code minCount} is authoritative,
         *       the existing max is preserved unless it now falls below the new min, in which
         *       case it is raised to the new min.
         * </ul>
         *
         * Whichever of the last two cases actually adjusts the preserved field logs one DEBUG
         * line naming {@code context}, the supplied value and the adjusted value, so the change
         * is attributable. A both-supplied-and-consistent call, or a supplied value that already
         * agrees with the baseline, logs nothing.
         *
         * @param context a short, log-friendly description of what is being resolved (spec
         *                feature id plus the entity/biome being touched) — used only for the
         *                DEBUG/ERROR lines this method itself emits.
         * @return the resolved (min, max) pair, or {@code null} if the operation must be skipped.
         */
        @Nullable
        public Resolved resolve(int baselineMin, int baselineMax, String context) {
            if (minCount != null && maxCount != null) {
                if (minCount > maxCount) {
                    LOGGER.error("[BuildingBridges/Spawn] {} — set_count: supplied min_count {} > max_count {}, "
                            + "self-contradictory, operation skipped", context, minCount, maxCount);
                    return null;
                }
                return new Resolved(minCount, maxCount);
            }
            if (maxCount != null) {
                int resolvedMin = Math.min(baselineMin, maxCount);
                if (resolvedMin != baselineMin) {
                    LOGGER.debug("[BuildingBridges/Spawn] {} — set_count: max_count={} lowers preserved "
                            + "min_count {} -> {}", context, maxCount, baselineMin, resolvedMin);
                }
                return new Resolved(resolvedMin, maxCount);
            }
            // minCount != null here — the parser never builds a SetCount with both fields null.
            int resolvedMax = Math.max(baselineMax, minCount);
            if (resolvedMax != baselineMax) {
                LOGGER.debug("[BuildingBridges/Spawn] {} — set_count: min_count={} raises preserved "
                        + "max_count {} -> {}", context, minCount, baselineMax, resolvedMax);
            }
            return new Resolved(minCount, resolvedMax);
        }

        /** The resolved (min, max) pair a caller writes back onto the target {@code SpawnerData}. */
        public record Resolved(int minCount, int maxCount) {}
    }

    /**
     * {@code builder.getMobSpawnSettings().addMobCharge(type, charge, energyBudget)} — note the
     * argument transposition against the record's own {@code (energyBudget, charge)} field order
     * (SPEC.md section 0.3), worth a comment at whatever call site invokes it.
     */
    record SetSpawnCost(double energyBudget, double charge) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }
    }

    /** Removes any cost entry for the selected entities in matching biomes. */
    record ClearSpawnCost() implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }
    }

    /** Biome-wide {@code creatureGenerationProbability} — ignores {@code entities} entirely. */
    record SetCreatureProbability(float probability) implements SpawnOperation {
        @Override public Layer layer() { return Layer.DECLARATIVE; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.MODIFY; }
    }

    /**
     * Natural spawning permitted ONLY where the spec's biome/dimension selectors match — the
     * negative space of the selector, expressed two ways: in {@code Phase.REMOVE} the match is
     * inverted (every biome NOT matching has the selected entities' spawn entries stripped), and
     * at runtime the spawn is refused unless both the dimension and biome selectors agree. See
     * SPEC.md section 2.6.1.
     */
    record Lock() implements SpawnOperation {
        @Override public Layer layer() { return Layer.BOTH; }
        @Override public BiomeModifier.Phase phase() { return BiomeModifier.Phase.REMOVE; }
    }

    /** Natural spawning refused WHERE the selectors match — the runtime-only inverse of {@link Lock}. */
    record Deny() implements SpawnOperation {
        @Override public Layer layer() { return Layer.RUNTIME; }
        @Override public BiomeModifier.Phase phase() { return null; }
    }

    enum Layer { DECLARATIVE, RUNTIME, BOTH }
}
