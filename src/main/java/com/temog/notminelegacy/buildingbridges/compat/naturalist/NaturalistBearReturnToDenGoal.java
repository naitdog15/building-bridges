package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Before a wild bear sleeps, it has a 75 % chance to navigate back to its den first.
 * The remaining 25 % — and any bear that cannot find a valid path — fall through to the
 * native BearSleepGoal, which fires them to sleep wherever they stand.
 *
 * <p>Runs at goalSelector priority 9 (just above the native sleep goal) with the MOVE flag,
 * so it pre-empts sleep and holds movement until the bear arrives or the 20-second timeout
 * elapses.  On timeout the goal releases MOVE and BearSleepGoal takes over immediately.
 *
 * <p>Tamed bears never have a den (cleared on tame) and are silently skipped. Bears without
 * a den are also silently skipped.
 */
public class NaturalistBearReturnToDenGoal extends Goal {

    /** Blocks from den centre considered "arrived" — goal ends once within this radius. */
    private static final double ARRIVED_DIST_SQ = 9.0; // 3 blocks
    private static final int    TRAVEL_TIMEOUT  = 400; // 20 s max travel
    private static final double TRAVEL_SPEED    = 1.0;

    private final PathfinderMob      bear;
    private final IBearTameCompanion tame;
    private int  travelTicks;
    /** Cached den centre (Vec3) set at start() — avoids a getDenPos() + Vec3 allocation every tick. */
    private Vec3 denCenter;

    public NaturalistBearReturnToDenGoal(PathfinderMob bear) {
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (tame.buildingbridges$isTame()) return false;
        if (!tame.buildingbridges$hasDen()) return false;
        if (!(bear.level() instanceof ServerLevel)) return false;
        if (bear.getTarget() != null) return false;
        if (((com.starfish_studios.naturalist.common.entity.Bear) bear).isEating()) return false;
        if (!bear.getPassengers().isEmpty()) return false;
        if (bear.level().getDayTime() % 24000L < 12000L) return false; // daytime

        BlockPos den = tame.buildingbridges$getDenPos();
        // Already at the den — no need to travel.
        if (bear.distanceToSqr(Vec3.atCenterOf(den)) <= ARRIVED_DIST_SQ) return false;

        if (bear.getRandom().nextInt(100) >= BearConfig.DEN_RETURN_PERCENT.get()) return false;

        // Only commit if a path actually exists — no path means "rest here" fallback.
        return bear.getNavigation().createPath(den, 1) != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (travelTicks++ >= TRAVEL_TIMEOUT) return false;
        if (bear.getTarget() != null) return false;
        // Stop once within the arrival radius; BearSleepGoal fires on the next tick.
        return bear.distanceToSqr(denCenter) > ARRIVED_DIST_SQ;
    }

    @Override
    public void start() {
        travelTicks = 0;
        BlockPos den = tame.buildingbridges$getDenPos();
        denCenter = Vec3.atCenterOf(den);
        bear.getNavigation().moveTo(den.getX() + 0.5, den.getY(), den.getZ() + 0.5, TRAVEL_SPEED);
    }

    @Override
    public void stop() {
        bear.getNavigation().stop();
        denCenter = null;
    }
}
