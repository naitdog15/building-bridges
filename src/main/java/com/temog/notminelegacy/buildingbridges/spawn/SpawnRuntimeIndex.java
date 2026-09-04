package com.temog.notminelegacy.buildingbridges.spawn;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the runtime spawn guard needs, precomputed at datapack-reload time and published
 * behind one volatile field ({@link SpawnLoader#runtimeIndex()}) so a spawn-placement check that
 * matches no rule costs one volatile read and one branch — SPEC.md section 3.4.3.
 *
 * <p>{@link RuntimeIndex} bundles every derived view into a single record deliberately.
 * {@code CollisionLoader} publishes two volatile maps with two sequential writes, which leaves a
 * window where a reader sees the new first index paired with a stale second one. For a spawn
 * veto a torn read means a rule that half-applies; one record, one write, no window.
 */
public final class SpawnRuntimeIndex {

    private SpawnRuntimeIndex() {}

    /**
     * @param armed     true when at least one surviving spec contributed a {@code lock}/
     *                  {@code deny} rule; false is the framework's ~free idle state.
     * @param byEntity  exact-id rules, keyed for O(1) lookup by the spawning entity type.
     * @param tagRules  rules selected by an entity tag rather than a direct id — checked only
     *                  when non-empty, and empty whenever no spec uses an entity tag.
     * @param anyReason the union of every rule's {@code spawn_reasons}, tested once up front so
     *                  an out-of-scope {@link MobSpawnType} (a mob spawner, a spawn egg, ...)
     *                  never reaches the per-entity lookup at all.
     * @param ruleCount total compiled rule count, reported by the startup summary.
     */
    public record RuntimeIndex(
            boolean armed,
            Map<EntityType<?>, List<RuntimeRule>> byEntity,
            List<RuntimeRule> tagRules,
            Set<MobSpawnType> anyReason,
            int ruleCount
    ) {
        public static final RuntimeIndex EMPTY = new RuntimeIndex(false, Map.of(), List.of(), Set.of(), 0);
    }

    /**
     * One compiled {@code lock}/{@code deny} rule. Package-private: only {@link SpawnLoader}
     * (which builds it) and the runtime guard that reads {@link SpawnLoader#runtimeIndex()}
     * live in this package.
     */
    record RuntimeRule(String feature, Kind kind, @Nullable SpawnSpec.BiomeSelector biomes,
                        SpawnSpec.DimensionSelector dimensions, Set<MobSpawnType> reasons,
                        @Nullable TagKey<EntityType<?>> entityTag) {

        enum Kind { LOCK, DENY }

        /**
         * The exact veto condition, SPEC.md section 3.4.2. The dimension test always precedes
         * the biome test — a hash-set hit on a value already in hand versus a biome-source
         * lookup that touches the world — and short-circuits it whenever the dimension check
         * alone already settles the answer.
         */
        boolean denies(ServerLevelAccessor level, BlockPos pos, MobSpawnType reason) {
            if (!reasons.contains(reason)) return false;

            boolean dimensionPermits = dimensions.isAny() || dimensions.permits(level.getLevel().dimension());

            if (kind == Kind.DENY) {
                // deny denies WHERE it matches: dimension must permit AND biome must match.
                if (!dimensionPermits) return false;
                return biomes == null || biomes.matches(level.getBiome(pos));
            }
            // lock denies where it FAILS to match: dimension refuses OR biome fails to match.
            if (!dimensionPermits) return true;
            return biomes != null && !biomes.matches(level.getBiome(pos));
        }
    }
}
