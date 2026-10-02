package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Two-phase den defence — detection then guarded response, never immediate aggro.
 *
 * <p><b>Detection:</b> Every second while idle, each adult den-owning bear scans a
 * marker-centered den volume for survival players or living mobs that (a) are not exempt
 * (creepers, endermen, other bears), and (b) cannot see the sky — confirming they are
 * underground rather than on the open surface nearby. When a match is found the intruder's
 * position is <em>snapshot</em> at that moment and never updated; this is the coordinate
 * the bear navigates to.
 *
 * <p><b>Return phase (priority 7):</b> The bear navigates to the snapshot position.
 * This goal preempts wandering/sleeping (8–9) but yields to all active tasks
 * (foraging 3, raiding 5, standoff 6), so the bear finishes what it is doing first.
 *
 * <p><b>Confront:</b> When the bear arrives within 8 blocks of the snapshot the den
 * marker is used as a reference box. If the intruder is still inside that den volume,
 * the intruder becomes the bear's attack target (MeleeAttackGoal then owns the chase).
 * If no qualifying entity is found, the alert drops and the bear returns to normal tasks.
 *
 * <p>Tamed bears never have a den (cleared on tame), so this goal silently skips them.
 * Cubs use {@link NaturalistBearCubReactionGoal} instead.
 */
public class NaturalistBearDenDefenseGoal extends Goal {

    /** X/Z half-size of the defended den volume around the buried marker. */
    private static final double DEN_BOUNDS_XZ = 12.0;
    /** Blocks below the marker still treated as the den volume. */
    private static final double DEN_BOUNDS_Y_BELOW = 2.0;
    /** Blocks above the marker still treated as the den volume. */
    private static final double DEN_BOUNDS_Y_ABOVE = 8.0;

    /** Bear must be this close to the snapshot position to enter the confront check. */
    private static final double ARRIVE_DIST_SQ = 64.0; // 8 blocks²

    private static final int SCAN_INTERVAL = 20; // canUse scan cadence (1 s)
    private static final int RESPONSE_TIMEOUT = 200; // 10 s; don't hold MOVE forever on a bad path

    private final PathfinderMob      bear;
    private final IBearTameCompanion tame;

    @Nullable private LivingEntity alertedIntruder;
    /** Snapshot of the intruder's position at detection — never updated after canUse(). */
    @Nullable private Vec3 alertedPos;

    private int scanCooldown;
    private int repathCooldown;
    private int responseTicks;

    public NaturalistBearDenDefenseGoal(PathfinderMob bear) {
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    // ----------------------------------------------------------------
    //  Detection — called every tick while the goal is NOT running
    // ----------------------------------------------------------------

    @Override
    public boolean canUse() {
        if (--scanCooldown > 0) return false;
        scanCooldown = SCAN_INTERVAL;
        if (bear.isBaby()) return false;
        if (!tame.buildingbridges$hasDen()) return false;
        if (!(bear.level() instanceof ServerLevel sl)) return false;

        BlockPos den = tame.buildingbridges$getDenPos();
        if (den == null) return false;
        AABB denBounds = denBounds(den);

        List<LivingEntity> candidates = sl.getEntitiesOfClass(
            LivingEntity.class,
            denBounds,
            e -> e.isAlive()
                && e != bear
                && !EcosystemTameGuard.isProtectedPet(e)
                && isInsideDenBounds(e, denBounds)
                && !sl.canSeeSky(e.blockPosition())   // must be underground, not on the open surface
                && isIntruder(e));

        if (candidates.isEmpty()) return false;

        // Choose the intruder nearest the den marker (deepest in = highest threat).
        LivingEntity nearest  = null;
        double       minDistSq = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = e.distanceToSqr(den.getX() + 0.5, den.getY() + 0.5, den.getZ() + 0.5);
            if (d < minDistSq) { minDistSq = d; nearest = e; }
        }

        alertedIntruder = nearest;
        alertedPos      = nearest.position(); // snapshot — frozen at this moment
        return true;
    }

    // ----------------------------------------------------------------
    //  Lifecycle
    // ----------------------------------------------------------------

    @Override
    public void start() {
        repathCooldown = 0;
        responseTicks = 0;
        if (!navigateToSnapshot()) clearAlert();
    }

    @Override
    public boolean canContinueToUse() {
        BlockPos den = tame.buildingbridges$getDenPos();
        return alertedIntruder != null
                && alertedIntruder.isAlive()
                && alertedPos != null
                && responseTicks < RESPONSE_TIMEOUT
                && den != null
                && isIntruder(alertedIntruder)
                && isInsideDenBounds(alertedIntruder, denBounds(den));
    }

    @Override
    public void tick() {
        if (alertedIntruder == null || alertedPos == null) return;
        responseTicks++;
        if (!alertedIntruder.isAlive()) { clearAlert(); return; }

        // Still en-route — repath occasionally in case the nav stalls.
        if (bear.distanceToSqr(alertedPos.x, alertedPos.y, alertedPos.z) > ARRIVE_DIST_SQ) {
            if (bear.getNavigation().isDone()) { clearAlert(); return; }
            if (--repathCooldown <= 0) {
                repathCooldown = 20;
                if (!navigateToSnapshot()) clearAlert();
            }
            return;
        }

        // Arrived at the snapshot — check if the intruder is still near the den marker.
        BlockPos den  = tame.buildingbridges$getDenPos();
        if (den == null) { clearAlert(); return; }
        if (isInsideDenBounds(alertedIntruder, denBounds(den))) {
            bear.setTarget(alertedIntruder);
            tame.buildingbridges$modifyTemper(1); // provoked by intrusion
        }

        // Alert resolved — attack or stand-down, either way resume normal tasks.
        clearAlert();
    }

    @Override
    public void stop() {
        clearAlert();
    }

    // ----------------------------------------------------------------

    private boolean navigateToSnapshot() {
        if (alertedPos == null) return false;
        return bear.getNavigation().moveTo(alertedPos.x, alertedPos.y, alertedPos.z, 1.0);
    }

    private void clearAlert() {
        alertedIntruder = null;
        alertedPos      = null;
    }

    private boolean isIntruder(LivingEntity e) {
        if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
        if (!(e instanceof Mob)) return false;
        if (e instanceof Creeper) return false;  // excluded — normal mob avoidance
        if (e instanceof EnderMan) return false; // excluded — normal mob avoidance
        if (e.getType() == bear.getType()) return false; // bears use standoff system
        return true;
    }

    private static AABB denBounds(BlockPos den) {
        double x = den.getX() + 0.5;
        double z = den.getZ() + 0.5;
        return new AABB(
                x - DEN_BOUNDS_XZ, den.getY() - DEN_BOUNDS_Y_BELOW, z - DEN_BOUNDS_XZ,
                x + DEN_BOUNDS_XZ, den.getY() + DEN_BOUNDS_Y_ABOVE, z + DEN_BOUNDS_XZ);
    }

    private static boolean isInsideDenBounds(LivingEntity entity, AABB bounds) {
        return entity.getBoundingBox().intersects(bounds);
    }
}
