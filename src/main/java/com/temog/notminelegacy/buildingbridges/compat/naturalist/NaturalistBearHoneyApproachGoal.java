package com.temog.notminelegacy.buildingbridges.compat.naturalist;

/** Tamed (temper 1-3) or wild IS_HONEYED (temper 1-3) bear approaches the nearest player holding honey. */
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import java.util.EnumSet;
import java.util.UUID;

public class NaturalistBearHoneyApproachGoal extends Goal {

    private static final double START_DIST_SQ  = 64.0D;  // 8 blocks — range at which approach activates
    private static final double STOP_DIST_SQ   = 9.0D;   // 3 blocks — stop when this close
    private static final int    WILD_SCAN_TICKS = 20;    // only scan for wild honey-holders every 20 ticks

    private final PathfinderMob mob;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private Player owner;
    private int wildScanCooldown;

    public NaturalistBearHoneyApproachGoal(PathfinderMob mob) {
        this.mob = mob;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) mob;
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

    // Re-use the cached owner reference; only call getPlayerByUUID when it goes stale.
    private Player freshOwner() {
        if (owner == null || !owner.isAlive()) owner = resolveOwner();
        return owner;
    }

    private Player findNearbyHoneyHolder() {
        // Scan players within 12 blocks; return the nearest one holding honey.
        return mob.level().getNearestPlayer(
            mob.getX(), mob.getY(), mob.getZ(), 12.0D,
            p -> p instanceof Player pl && holdsHoney(pl)
        );
    }

    private boolean holdsHoney(Player p) {
        ItemStack main = p.getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack off  = p.getItemInHand(InteractionHand.OFF_HAND);
        return NaturalistBearDevourHoneyGoal.isHoneyItem(main)
            || NaturalistBearDevourHoneyGoal.isHoneyItem(off);
    }

    @Override
    public boolean canUse() {
        IBearTameCompanion c = companion();
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        int temper = c.buildingbridges$getTemper();
        if (temper < 1 || temper > 3) return false;

        Player target;
        if (c.buildingbridges$isTame()) {
            // Tamed: approach own owner when they hold honey (temper 1–3).
            target = freshOwner();
            if (target == null || !holdsHoney(target)) return false;
        } else {
            // Wild: only when honeyed — approach any nearby player holding honey.
            if (!c.buildingbridges$isHoneyed()) return false;
            // Throttle the spatial scan — wild bears re-check every WILD_SCAN_TICKS ticks.
            if (wildScanCooldown-- > 0) return false;
            wildScanCooldown = WILD_SCAN_TICKS;
            target = findNearbyHoneyHolder();
            if (target == null) return false;
        }
        this.owner = target;
        return mob.distanceToSqr(target) > START_DIST_SQ;
    }

    @Override
    public boolean canContinueToUse() {
        IBearTameCompanion c = companion();
        if (c.buildingbridges$isOrderedToSit()) return false;
        if (mob.isVehicle()) return false;
        int temper = c.buildingbridges$getTemper();
        if (temper < 1 || temper > 3) return false;
        if (owner == null || !holdsHoney(owner)) return false;
        if (!c.buildingbridges$isTame() && !c.buildingbridges$isHoneyed()) return false;
        return mob.distanceToSqr(owner) > STOP_DIST_SQ;
    }

    @Override
    public void start() {
        // owner already populated by canUse() — no second lookup needed.
        if (owner == null) return;
        natBear.setSniffing(true);
        mob.getNavigation().moveTo(owner, 1.1D);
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
            mob.getNavigation().moveTo(owner, 1.1D);
        }
    }
}
