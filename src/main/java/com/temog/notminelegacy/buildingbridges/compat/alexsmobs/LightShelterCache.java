package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;

/**
 * Cached result of a cockroach light-shelter search.
 *
 * <p>Lives in this (non-mixin) package on purpose: it is referenced by the static cache
 * map merged into {@code EntityCockroach} via {@code AlexsMobsCockroachGapMixin}. Nested
 * types declared inside a mixin class live in the mixin package and cannot be loaded
 * directly by the JVM (Mixin throws {@code IllegalClassLoadError}), so this must be a
 * top-level type outside the mixin package.
 */
public record LightShelterCache(long expiresAt, BlockPos target) {
}
