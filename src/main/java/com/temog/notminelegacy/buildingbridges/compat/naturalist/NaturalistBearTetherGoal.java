package com.temog.notminelegacy.buildingbridges.compat.naturalist;

/** Tamed IS_HONEYED bear (temper 2) navigates back to owner when it drifts beyond tether range. */
import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import java.util.EnumSet;
import java.util.UUID;

public class NaturalistBearTetherGoal extends Goal {

    // Distances read from config at use-sites (TETHER = honeyedTetherDist, SETTLE = half that).

    private final PathfinderMob mob;
    private Player owner;

    public NaturalistBearTetherGoal(PathfinderMob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    private IBearTameCompanion companion() {
        return (IBearTameCompanion) mob;
    }

    private Player resolveOwner() {
        UUID uuid = companion().buildingbridges$getOwnerUUID();
        if (uuid == null || !(mob.level() instanceof ServerLevel sl)) return null;
        return sl.getPlayerByUUID(uuid);
    }

    private Player freshOwner() {
        if (owner == null || !owner.isAlive()) owner = resolveOwner();
        return owner;
    }

    @Override
    public boolean canUse() {
        IBearTameCompanion c = companion();
        if (!c.buildingbridges$isTame()) return false;
        if (!c.buildingbridges$isHoneyed()) return false;
        if (c.buildingbridges$getTemper() != 2) return false;
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        Player p = freshOwner();
        if (p == null) return false;
        double tether = BearConfig.HONEYED_TETHER_DIST.get();
        return mob.distanceToSqr(p) > tether * tether;
    }

    @Override
    public boolean canContinueToUse() {
        IBearTameCompanion c = companion();
        if (!c.buildingbridges$isTame()) return false;
        if (!c.buildingbridges$isHoneyed()) return false;
        if (c.buildingbridges$getTemper() != 2) return false;
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        if (owner == null) return false;
        double settle = BearConfig.HONEYED_TETHER_DIST.get() / 2.0;
        return mob.distanceToSqr(owner) > settle * settle;
    }

    @Override
    public void start() {
        // owner already populated by freshOwner() in canUse() — no second lookup needed.
        if (owner == null) return;
        mob.getNavigation().moveTo(owner, 1.0D);
    }

    @Override
    public void stop() {
        owner = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (owner == null) return;
        double settleTick = BearConfig.HONEYED_TETHER_DIST.get() / 2.0;
        if (mob.getNavigation().isDone() && mob.distanceToSqr(owner) > settleTick * settleTick) {
            mob.getNavigation().moveTo(owner, 1.0D);
        }
    }
}
