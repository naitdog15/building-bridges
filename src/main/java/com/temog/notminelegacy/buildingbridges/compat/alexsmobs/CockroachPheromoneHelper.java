package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

public final class CockroachPheromoneHelper {
    private static final ResourceLocation BUG_PHEROMONES = new ResourceLocation("alexsmobs", "bug_pheromones");
    private static final int SOURCE_CACHE_TICKS = 10;
    private static final int SOURCE_CACHE_CELL_SHIFT = 3;
    private static final Map<Level, Map<Long, SourceCache>> SOURCE_CACHE = new WeakHashMap<>();

    private CockroachPheromoneHelper() {}

    public static boolean hasBugPheromones(LivingEntity entity) {
        for (MobEffectInstance effect : entity.getActiveEffects()) {
            if (isBugPheromoneEffect(effect.getEffect())) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBugPheromonePotion(ThrownPotion potion) {
        return PotionUtils.getMobEffects(potion.getItem()).stream()
                .anyMatch(effect -> isBugPheromoneEffect(effect.getEffect()));
    }

    public static boolean isBugPheromoneCloud(AreaEffectCloud cloud) {
        return cloud.getPotion().getEffects().stream()
                .anyMatch(effect -> isBugPheromoneEffect(effect.getEffect()));
    }

    public static boolean hasBugPheromoneSourceNearby(LivingEntity entity, double radius) {
        return findBugPheromoneSourceNearby(entity, radius) != null;
    }

    public static Vec3 findBugPheromoneSourceNearby(LivingEntity entity, double radius) {
        Level level = entity.level();
        long gameTime = level.getGameTime();
        Map<Long, SourceCache> levelCache = SOURCE_CACHE.computeIfAbsent(level, ignored -> new HashMap<>());
        long key = sourceCacheKey(entity, radius);
        SourceCache cache = levelCache.get(key);
        if (cache != null && cache.expiresAt > gameTime) {
            return cache.source;
        }

        Vec3 source = findNearestBugPheromoneSource(entity, radius);
        levelCache.put(key, new SourceCache(gameTime + SOURCE_CACHE_TICKS, source));
        if (levelCache.size() > 512) {
            levelCache.entrySet().removeIf(entry -> entry.getValue().expiresAt <= gameTime);
        }
        return source;
    }

    private static Vec3 findNearestBugPheromoneSource(LivingEntity entity, double radius) {
        AABB searchBox = entity.getBoundingBox().inflate(radius);
        Vec3 source = null;
        double bestDistance = Double.MAX_VALUE;

        for (LivingEntity living : entity.level().getEntitiesOfClass(LivingEntity.class, searchBox,
                living -> living != entity && hasBugPheromones(living))) {
            double distance = entity.distanceToSqr(living);
            if (distance < bestDistance) {
                bestDistance = distance;
                source = living.position();
            }
        }
        source = nearestEntityPosition(entity, source, bestDistance, AreaEffectCloud.class,
                searchBox, CockroachPheromoneHelper::isBugPheromoneCloud);
        bestDistance = source == null ? Double.MAX_VALUE : entity.distanceToSqr(source);
        return nearestEntityPosition(entity, source, bestDistance, ThrownPotion.class,
                searchBox, CockroachPheromoneHelper::isBugPheromonePotion);
    }

    private static <T extends Entity> Vec3 nearestEntityPosition(LivingEntity entity, Vec3 currentSource,
            double currentBestDistance, Class<T> entityClass, AABB searchBox, java.util.function.Predicate<T> predicate) {
        Vec3 source = currentSource;
        double bestDistance = currentBestDistance;
        for (T nearby : entity.level().getEntitiesOfClass(entityClass, searchBox, predicate)) {
            double distance = entity.distanceToSqr(nearby);
            if (distance < bestDistance) {
                bestDistance = distance;
                source = nearby.position();
            }
        }
        return source;
    }

    /** Packed cell key (no per-call String building — this runs every tick per cockroach).
     *  BlockPos.asLong packs the shifted cell; radius (< 31) folds in without collisions. */
    private static long sourceCacheKey(LivingEntity entity, double radius) {
        net.minecraft.core.BlockPos pos = entity.blockPosition();
        long cell = net.minecraft.core.BlockPos.asLong(
                pos.getX() >> SOURCE_CACHE_CELL_SHIFT,
                pos.getY() >> SOURCE_CACHE_CELL_SHIFT,
                pos.getZ() >> SOURCE_CACHE_CELL_SHIFT);
        return cell * 31L + (int) Math.ceil(radius);
    }

    private static boolean isBugPheromoneEffect(MobEffect effect) {
        return BUG_PHEROMONES.equals(ForgeRegistries.MOB_EFFECTS.getKey(effect));
    }

    private record SourceCache(long expiresAt, Vec3 source) {}
}
