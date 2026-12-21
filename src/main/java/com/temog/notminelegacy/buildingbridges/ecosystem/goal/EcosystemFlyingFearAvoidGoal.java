package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Flying-safe counterpart of {@link EcosystemFearAvoidGoal}. Vanilla's AvoidEntityGoal picks a
 * flee spot on ground-stability rules, which rejects mid-air points for flying navigation, so a
 * flyer would rarely flee. This goal flees up to ~10 blocks directly away from the nearest feared
 * entity in 3D, shortening the vector to the farthest collision-free point, and paths there with
 * the mob's own navigation. Vanilla types only; same fear lookup as {@link EcosystemFearAvoidGoal}
 * (spec fears + RESPONSE_FLEE + juvenile-prey exclusion). While idle the scan is throttled by a
 * randomized 5-10 tick game-time scan deadline, and the spec is fetched once per scan (not per candidate).
 */
public class EcosystemFlyingFearAvoidGoal extends Goal {

    private static final int FLEE_DISTANCE = 10;
    private static final int MAX_RUN_TICKS = 80;

    private final PathfinderMob mob;
    private final double detectRange;
    private final double speed;
    @Nullable
    private final ResourceLocation mobTypeId;

    @Nullable
    private Path path;
    private long runDeadline;
    private long nextScanTime;

    public EcosystemFlyingFearAvoidGoal(PathfinderMob mob, double detectRange, double speed) {
        this.mob = mob;
        this.detectRange = detectRange;
        this.speed = speed;
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    private static boolean isFeared(EcosystemSpec spec, LivingEntity candidate) {
        if (!spec.isFear(candidate.getType()) || !EcosystemSpec.RESPONSE_FLEE.equals(spec.defenseResponse)) {
            return false;
        }
        return !(candidate.isBaby() && spec.isJuvenilePrey(candidate.getType()));
    }

    @Override
    public boolean canUse() {
        if (!CrittersBridgeConfig.bridgeEnabled() || !CrittersBridgeConfig.FLYING_FEAR_AVOID.get() || EcosystemTameGuard.mustNotAct(mob)) {
            return false;
        }
        long now = mob.level().getGameTime();
        if (now < nextScanTime) return false;
        nextScanTime = now + 5 + mob.getRandom().nextInt(6);
        EcosystemSpec spec = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        if (spec == null || !EcosystemSpec.RESPONSE_FLEE.equals(spec.defenseResponse)) return false;
        List<LivingEntity> found = mob.level().getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(detectRange),
                e -> e != mob && e.isAlive() && isFeared(spec, e) && mob.hasLineOfSight(e)
                        && mob.distanceToSqr(e) <= detectRange * detectRange);
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : found) {
            double d = mob.distanceToSqr(e);
            if (d < best) {
                best = d;
                nearest = e;
            }
        }
        if (nearest == null) return false;

        Vec3 from = mob.position();
        Vec3 away = from.subtract(nearest.position());
        if (away.lengthSqr() < 1.0E-4D) {
            away = new Vec3(mob.getRandom().nextDouble() - 0.5D, 0.2D, mob.getRandom().nextDouble() - 0.5D);
        }
        Vec3 target = clampToFree(from, away.normalize());
        if (target == null || nearest.position().distanceToSqr(target) <= nearest.position().distanceToSqr(from)) {
            return false;
        }
        PathNavigation nav = mob.getNavigation();
        Path p = nav.createPath(target.x, target.y, target.z, 0);
        if (p == null) return false;
        this.path = p;
        return true;
    }

    /** Walks from {@code from} along {@code dir} up to FLEE_DISTANCE, stopping at the last free point. */
    @Nullable
    private Vec3 clampToFree(Vec3 from, Vec3 dir) {
        Vec3 last = null;
        int minY = mob.level().getMinBuildHeight() + 1;
        int maxY = mob.level().getMaxBuildHeight() - 2;
        for (int i = 1; i <= FLEE_DISTANCE; i++) {
            Vec3 p = from.add(dir.scale(i));
            if (p.y < minY || p.y > maxY) break;
            BlockPos bp = BlockPos.containing(p);
            if (!mob.level().hasChunkAt(bp)
                    || !mob.level().getBlockState(bp).getCollisionShape(mob.level(), bp).isEmpty()) {
                break;
            }
            last = p;
        }
        // Require a meaningful escape run (>= 4 blocks); otherwise let other goals act.
        return last != null && last.distanceToSqr(from) >= 16.0D ? last : null;
    }

    @Override
    public void start() {
        this.runDeadline = mob.level().getGameTime() + MAX_RUN_TICKS;
        if (path != null) {
            mob.getNavigation().moveTo(path, speed);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return !EcosystemTameGuard.mustNotAct(mob)
                && CrittersBridgeConfig.bridgeEnabled()
                && CrittersBridgeConfig.FLYING_FEAR_AVOID.get()
                && mobTypeId != null && EcosystemLoader.get(mobTypeId) != null
                && !mob.getNavigation().isDone()
                && mob.level().getGameTime() < runDeadline;
    }

    @Override
    public void tick() {
        // timeout is a game-time deadline set in start(); tick() may run only every other game tick
    }

    @Override
    public void stop() {
        this.path = null;
        mob.getNavigation().stop();
    }
}
