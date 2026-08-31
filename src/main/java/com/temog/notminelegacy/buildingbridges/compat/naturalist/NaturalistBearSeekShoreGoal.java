package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Drives a Naturalist bear back to dry land whenever it is floating in water with no
 * active purpose. This fires after a hunt ends, after aborting a dive, or any time the
 * bear wanders into water and the native stroll goal fails to redirect it to shore.
 *
 * <p>Priority 8 — below all active behaviours (foraging 3-5, standoff 2, den defence 7)
 * but above the den-return goals (9). The bear always finishes what it's doing before
 * this takes over.
 *
 * <p>Uses ground nav (the default, non-swim pair) at a gentle speed so it cooperates
 * naturally with the FloatGoal that keeps the bear at the surface while it paddles across.
 */
public class NaturalistBearSeekShoreGoal extends Goal {

    private static final int    SCAN_INTERVAL    = 30;   // ticks between canUse() land scans
    private static final int    LAND_SCAN_RADIUS = 24;   // block radius to search for shore
    private static final double SHORE_SPEED      = 0.65D;
    private static final int    REPATH_INTERVAL  = 20;   // re-issue moveTo if path stalls
    // Per-tick velocity impulse applied while ascending from depth (same constant as FishHuntGoal
    // DIVE_IMPULSE). Ground nav can't path through water, so we drive the bear up directly until
    // it reaches the surface, then hand off to the nav for the surface paddle to shore.
    private static final double SURFACE_IMPULSE  = 0.10D;

    private final PathfinderMob      bear;
    private final IBearTameCompanion tame;

    private BlockPos shorePos;
    private int      scanCooldown;
    private int      pathTick;

    public NaturalistBearSeekShoreGoal(PathfinderMob bear) {
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!bear.isInWater()) return false;
        if (bear.isBaby()) return false;
        if (bear.isVehicle()) return false;
        if (tame.buildingbridges$isOrderedToSit()) return false;
        if (tame.buildingbridges$isFishHunting()) return false;
        if (--scanCooldown > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        shorePos = findNearbyLand();
        return shorePos != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (!bear.isInWater()) return false;
        if (tame.buildingbridges$isFishHunting()) return false;
        if (bear.isVehicle()) return false;
        return shorePos != null;
    }

    @Override
    public void start() {
        pathTick = 0;
        navigate();
    }

    @Override
    public void stop() {
        bear.getNavigation().stop();
        shorePos = null;
    }

    @Override
    public void tick() {
        pathTick++;
        if (bear.isUnderWater()) {
            // Ground nav cannot path through water. Drive directly upward (and toward shore
            // when known) using the same blended-impulse approach as FishHuntGoal's RETURN
            // ascent. Once the bear reaches the surface, the nav picks up and paddles to shore.
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            Vec3 cur = bear.getDeltaMovement();
            if (shorePos != null) {
                Vec3 toShore = new Vec3(
                    shorePos.getX() + 0.5D - bear.getX(),
                    shorePos.getY() + 1.5D - bear.getY(), // +1.5 gives upward bias toward the bank
                    shorePos.getZ() + 0.5D - bear.getZ()
                );
                Vec3 dir = toShore.lengthSqr() > 0.5D ? toShore.normalize() : new Vec3(0, 1, 0);
                bear.setDeltaMovement(
                    cur.x * 0.8D + dir.x * SURFACE_IMPULSE,
                    cur.y * 0.8D + dir.y * SURFACE_IMPULSE,
                    cur.z * 0.8D + dir.z * SURFACE_IMPULSE
                );
            } else {
                // Shore not yet known — ascend straight up; scan fires every REPATH_INTERVAL.
                bear.setDeltaMovement(cur.x * 0.8D, cur.y * 0.8D + SURFACE_IMPULSE, cur.z * 0.8D);
            }
            // Re-scan for shore while ascending so we have a target once we surface.
            if (pathTick % REPATH_INTERVAL == 0) shorePos = findNearbyLand();
            return;
        }
        if (pathTick % REPATH_INTERVAL == 0 || bear.getNavigation().isDone()) {
            if (shorePos == null) shorePos = findNearbyLand();
            if (shorePos != null) navigate();
        }
    }

    private void navigate() {
        bear.getNavigation().moveTo(
            shorePos.getX() + 0.5, shorePos.getY(), shorePos.getZ() + 0.5, SHORE_SPEED);
    }

    private BlockPos findNearbyLand() {
        Level level = bear.level();
        BlockPos origin = bear.blockPosition();
        // Ascend to the water surface before scanning so the search window is anchored
        // at shore level, not at whatever depth the bear is currently at. Without this,
        // a submerged bear searches dy=-1..1 around its underwater Y and never finds land.
        BlockPos.MutableBlockPos surf = new BlockPos.MutableBlockPos(origin.getX(), origin.getY(), origin.getZ());
        while (surf.getY() < origin.getY() + 48 && !level.getFluidState(surf).isEmpty())
            surf.move(Direction.UP);
        int surfaceY = surf.getY();

        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestSq = Double.MAX_VALUE;
        for (int dx = -LAND_SCAN_RADIUS; dx <= LAND_SCAN_RADIUS; dx++) {
            for (int dz = -LAND_SCAN_RADIUS; dz <= LAND_SCAN_RADIUS; dz++) {
                for (int dy = -2; dy <= 4; dy++) {
                    m.set(origin.getX() + dx, surfaceY + dy, origin.getZ() + dz);
                    if (!level.getFluidState(m).isEmpty()) continue;
                    if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) continue;
                    if (!level.getFluidState(m.below()).isEmpty()) continue;
                    if (level.getBlockState(m.below()).getCollisionShape(level, m.below()).isEmpty()) continue;
                    double d = origin.distSqr(m);
                    if (d < bestSq) { bestSq = d; best = m.immutable(); }
                }
            }
        }
        return best;
    }
}
