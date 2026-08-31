package com.temog.notminelegacy.buildingbridges.compat.naturalist;

/** Tamed IS_HONEYED bear (temper 1) closely follows its owner. */
import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import java.util.EnumSet;
import java.util.UUID;

public class NaturalistBearFollowWhenHoneyed extends Goal {

    private static final double START_DIST_SQ = 49.0D;
    private static final double STOP_DIST_SQ = 9.0D;

    private final PathfinderMob mob;
    private final Bear natBear;
    private Player owner;

    public NaturalistBearFollowWhenHoneyed(PathfinderMob mob) {
        this.mob = mob;
        this.natBear = (Bear) mob;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private IBearTameCompanion companion() {
        return (IBearTameCompanion) mob;
    }

    private Player resolveOwner() {
        UUID uuid = companion().buildingbridges$getOwnerUUID();
        if (uuid == null || !(mob.level() instanceof ServerLevel sl)) return null;
        return sl.getPlayerByUUID(uuid);
    }

    // Cache the resolved owner so getPlayerByUUID() is called only when the cached
    // reference goes stale (owner disconnects / dies), not every tick.
    private Player freshOwner() {
        if (owner == null || !owner.isAlive()) owner = resolveOwner();
        return owner;
    }

    @Override
    public boolean canUse() {
        IBearTameCompanion c = companion();
        if (!c.buildingbridges$isTame()) return false;
        if (!c.buildingbridges$isHoneyed()) return false;
        if (c.buildingbridges$getTemper() != 1) return false;
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        Player p = freshOwner();
        if (p == null) return false;
        return mob.distanceToSqr(p) > START_DIST_SQ;
    }

    @Override
    public boolean canContinueToUse() {
        IBearTameCompanion c = companion();
        if (!c.buildingbridges$isTame()) return false;
        if (!c.buildingbridges$isHoneyed()) return false;
        if (c.buildingbridges$getTemper() != 1) return false;
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        if (owner == null) return false;
        return mob.distanceToSqr(owner) > STOP_DIST_SQ;
    }

    @Override
    public void start() {
        // owner already populated by freshOwner() in canUse() — no second lookup needed.
        if (owner == null) return;
        if (natBear.isSleeping()) natBear.setSleeping(false);
        natBear.setSniffing(true);
        mob.getNavigation().moveTo(owner, 1.2D);
    }

    @Override
    public void stop() {
        natBear.setSniffing(false);
        owner = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (owner == null) return;
        mob.getLookControl().setLookAt(owner, 10.0F, (float) mob.getMaxHeadXRot());
        if (mob.distanceToSqr(owner) > STOP_DIST_SQ) {
            mob.getNavigation().moveTo(owner, 1.2D);
        } else {
            mob.getNavigation().stop();
        }
    }
}
