package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;

import java.util.EnumSet;

/**
 * Blocks pathfinding AI (Flag.MOVE) while a player is riding the bear so that
 * native wander/follow/sleep goals don't fight the rider. Actual movement is
 * handled by NaturalistBearTamingMixin.travel() — the client applies keyboard
 * input there and sends the vehicle position to the server.
 */
public class NaturalistBearRiderGoal extends Goal {

    private final PathfinderMob bear;

    public NaturalistBearRiderGoal(PathfinderMob bear) {
        this.bear = bear;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false;
        if (!(bear.getFirstPassenger() instanceof Player)) return false;
        if (!bear.isAlive()) return false;
        // Only block pathfinding at temper 1 (full rider control).
        // Temper 2: player rides but the bear roams freely under its own AI.
        if (bear instanceof IBearTameCompanion tame && tame.buildingbridges$getTemper() > 1) return false;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        bear.getNavigation().stop();
    }

    @Override
    public void stop() {
        bear.getNavigation().stop();
    }

    @Override
    public void tick() {
        Entity passenger = bear.getFirstPassenger();
        if (!(passenger instanceof Player rider)) return;

        // Stop pathfinding every tick — some goals re-start nav between ticks.
        bear.getNavigation().stop();

        // Sync head/body orientation with the rider so the bear turns with the camera.
        bear.setYRot(rider.getYRot());
        bear.yHeadRot = rider.getYHeadRot();
        bear.yBodyRot = bear.getYRot();
    }
}
