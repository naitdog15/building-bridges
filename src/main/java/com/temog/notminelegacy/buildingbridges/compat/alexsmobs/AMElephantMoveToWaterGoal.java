package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * First half of the grafted Naturalist water-drinking pair (see {@link IElephantBridge}):
 * walks an adult elephant to a shore block that has a water <em>source</em> beside it, then
 * hands off to {@link AMElephantDrinkWaterGoal} by setting the drinking flag.
 *
 * <p>Port of Naturalist's commented-out {@code ElephantMoveToWaterGoal} with its dead-code
 * bugs fixed:
 * <ul>
 *   <li>The scaffold set {@code drinking = true} in {@code stop()} unconditionally and never
 *       cleared {@code waterPos} on a failed approach — after one timed-out walk the elephant
 *       could never drink again ({@code canUse} required {@code waterPos == null}). Here the
 *       hand-off only happens when the shore was actually reached; a failed approach clears
 *       the memory and applies a short retry cooldown.</li>
 *   <li>The scaffold's shore test used {@code isFaceSturdy(..., Direction.DOWN)}; what the
 *       elephant needs is a sturdy TOP face to stand on (vanilla {@code MoveToBlockGoal}
 *       navigates to {@code blockPos.above()}).</li>
 * </ul>
 *
 * <p>Scan is 8×4 like the scaffold, but re-fires only every 400–800 ticks (vanilla default is
 * 200–400) and only while off drink-cooldown — a second area scan on a big mob isn't free
 * (same reasoning as the 16×4 ecosystem forage scan).
 *
 * <p><b>Herd drinking:</b> a live social prompt (a herd member started drinking — see
 * {@link IElephantBridge#buildingbridges$promptSocialDrink}) bypasses both the thirst
 * cooldown and the scan throttle (staggered a random ≤3 s so the herd doesn't move as one
 * frame-locked block), and when the elephant's own 8×4 scan can't see the pond yet, a
 * fallback scan around the <em>hinted water block</em> finds it a bank spot of its own —
 * the closest to where it's standing, so joiners spread along the shore instead of piling
 * onto the prompter's block.
 */
public class AMElephantMoveToWaterGoal extends MoveToBlockGoal {

    /** Naturalist's accepted approach distance to the shore block. */
    private static final double SHORE_ACCEPT_DIST = 2.5D;

    /** How far around a hinted water block the join-scan looks for a free bank spot. */
    private static final int HINT_SHORE_SCAN_RADIUS = 6;

    private final EntityElephant elephant;
    private final IElephantBridge bridge;

    public AMElephantMoveToWaterGoal(EntityElephant elephant) {
        super(elephant, 1.0D, 8, 4);
        this.elephant = elephant;
        this.bridge = (IElephantBridge) elephant;
    }

    @Override
    public boolean canUse() {
        if (elephant.isBaby()) return false;                       // scaffold's adult-only gate
        BlockPos hint = bridge.buildingbridges$getSocialDrinkHint();
        // A live herd prompt overrides the thirst cooldown (promptSocialDrink already
        // rejected elephants resting off a completed drink, so this only skips retry waits).
        if (hint == null && bridge.buildingbridges$hasDrinkCooldown()) return false;
        if (bridge.buildingbridges$isDrinking() || bridge.buildingbridges$getWaterPos() != null) return false;
        // Same interruption-safety gates as the forage goals: unridden, unprovoked, idle-handed.
        if (elephant.getControllingPassenger() != null || elephant.getControllingVillager() != null) return false;
        if (elephant.isSitting() || elephant.getTarget() != null) return false;
        if (!elephant.getMainHandItem().isEmpty() || elephant.aiItemFlag) return false;
        if (hint != null && this.nextStartTick > 0) {
            // Herd prompt: collapse the 400–800-tick scan throttle to a short random stagger.
            this.nextStartTick = Math.min(this.nextStartTick, 1 + elephant.getRandom().nextInt(60));
        }
        boolean scanning = this.nextStartTick <= 0;                // super will scan (vs just count down)
        if (super.canUse()) return true;
        // Own-radius scan came up empty but the herd is drinking somewhere close — walk to a
        // bank spot near the hinted water instead. Only on ticks super actually scanned, so
        // this stays behind the same throttle.
        return scanning && hint != null && findShoreNearHint(hint);
    }

    @Override
    public boolean canContinueToUse() {
        // Abort the walk the moment something more important happens; higher-priority goals
        // preempt via flags anyway, but a target/rider should also drop the shore memory below.
        return elephant.getTarget() == null
                && elephant.getControllingPassenger() == null
                && !this.isReachedTarget()
                && super.canContinueToUse();
    }

    @Override
    protected int nextStartTick(PathfinderMob mob) {
        return 400 + mob.getRandom().nextInt(400);
    }

    @Override
    public double acceptedDistance() {
        return SHORE_ACCEPT_DIST;
    }

    @Override
    public void stop() {
        super.stop();
        if (this.isReachedTarget() && bridge.buildingbridges$getWaterPos() != null
                && elephant.getTarget() == null && elephant.getControllingPassenger() == null) {
            bridge.buildingbridges$setDrinking(true);   // hand off to AMElephantDrinkWaterGoal
            bridge.buildingbridges$clearSocialDrinkHint();
        } else {
            // Failed/interrupted approach — forget this shore and rest briefly before retrying
            // (the scaffold left waterPos set forever here, permanently disabling drinking).
            // A still-live herd prompt deliberately bypasses this retry cooldown in canUse,
            // so a shoved-off-the-bank joiner keeps trying while the herd is at the pond.
            bridge.buildingbridges$setWaterPos(null);
            bridge.buildingbridges$setDrinkCooldown(IElephantBridge.DRINK_RETRY_COOLDOWN);
        }
    }

    /**
     * A shore block: standable (sturdy top face, air above) with a horizontally adjacent
     * water source at the same level. Remembers the water block itself, Naturalist-style —
     * vanilla's {@code findNearestBlock} returns on the first valid position, so the last
     * remembered candidate is always the chosen one.
     */
    @Override
    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        BlockPos water = adjacentWater(level, pos);
        if (water != null) {
            bridge.buildingbridges$setWaterPos(water);
            return true;
        }
        return false;
    }

    /**
     * Herd-prompt fallback: the elephant can't see water in its own 8×4 scan, but a herd
     * member is drinking at {@code hint}. Look for bank spots around that water block and
     * pick the one closest to this elephant — joiners approach from their own side of the
     * pond rather than converging on the prompter.
     */
    private boolean findShoreNearHint(BlockPos hint) {
        LevelReader level = elephant.level();
        if (elephant.distanceToSqr(Vec3.atCenterOf(hint)) > IElephantBridge.SOCIAL_HINT_MAX_DIST_SQ) return false;
        if (!level.getFluidState(hint).is(Fluids.WATER)) {
            bridge.buildingbridges$clearSocialDrinkHint();   // pond drained/moved — hint is stale
            return false;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -HINT_SHORE_SCAN_RADIUS; dx <= HINT_SHORE_SCAN_RADIUS; dx++) {
            for (int dz = -HINT_SHORE_SCAN_RADIUS; dz <= HINT_SHORE_SCAN_RADIUS; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    cursor.setWithOffset(hint, dx, dy, dz);
                    if (adjacentWater(level, cursor) == null) continue;
                    double distSq = elephant.distanceToSqr(
                            cursor.getX() + 0.5D, cursor.getY() + 1.0D, cursor.getZ() + 0.5D);
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        best = cursor.immutable();
                    }
                }
            }
        }
        if (best == null) return false;
        this.blockPos = best;                                    // MoveToBlockGoal navigates to blockPos.above()
        bridge.buildingbridges$setWaterPos(adjacentWater(level, best));
        return true;
    }

    /**
     * The water source horizontally adjacent to a standable shore block, or null if
     * {@code pos} is not a shore block. {@code Fluids.WATER} matches source blocks only
     * (flowing is {@code FLOWING_WATER}) — same as the scaffold; an elephant doesn't drink
     * from a dribble.
     */
    @Nullable
    private static BlockPos adjacentWater(LevelReader level, BlockPos pos) {
        if (!level.getFluidState(pos).isEmpty()) return null;
        if (!level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) return null;
        if (!level.getBlockState(pos.above()).isAir()) return null;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(direction);
            if (level.getFluidState(side).is(Fluids.WATER)) {
                return side.immutable();
            }
        }
        return null;
    }
}
