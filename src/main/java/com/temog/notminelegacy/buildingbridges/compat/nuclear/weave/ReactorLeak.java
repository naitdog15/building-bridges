package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.List;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A reactor that runs Veyrite rods leaks: every 40 ticks each registered controller gives the players within 6 blocks a
 * Veyrite-sourced dose of {@code round(12 x share x (1 - f / 2))} for 100 ticks, where share is the Veyrite rods' part of
 * the reactor's rods and f the Veyrite fade (so the leak grows as the rods fade), less what the shielding between takes.
 */
public final class ReactorLeak {
    public static final int PERIOD = 40;
    public static final double RANGE = 6.0D;
    public static final int TICKS = 100;
    private static final double BASE = 12.0D;

    private ReactorLeak() {}

    /** The leak dose of a controller, 0 when it runs no Veyrite. */
    public static int dose(ControllerCtx ctx) {
        if (ctx == null || ctx.veyriteRods() <= 0 || ctx.availableRods() <= 0) {
            return 0;
        }
        double share = Math.min(1.0D, (double) ctx.veyriteRods() / ctx.availableRods());
        return (int) Math.round(BASE * share * (1.0D - ctx.fade() / 2.0D));
    }

    /** Called from the level tick; does its work once every {@link #PERIOD} ticks. */
    public static void tick(ServerLevel level) {
        if (level.getGameTime() % PERIOD != 0L || ActiveRegistries.controllerCount(level) == 0) {
            return;
        }
        ActiveRegistries.forEachController(level, controller -> leak(level, controller));
    }

    private static void leak(ServerLevel level, BlockEntity controller) {
        if (!(controller instanceof WeaveCtxHolder holder)) {
            return;
        }
        int dose = dose(holder.buildingbridges$weaveCtx());
        if (dose <= 0) {
            return;
        }
        BlockPos pos = controller.getBlockPos();
        Vec3 centre = Vec3.atCenterOf(pos);
        List<? extends LivingEntity> near = WeaveGate.mobExposure()
                ? level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(RANGE))
                : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(RANGE));
        for (LivingEntity target : near) {
            if (target.distanceToSqr(centre) > RANGE * RANGE || !WeaveDose.canReceive(target)) {
                continue;
            }
            // Two shield rays of bounded length. A target this tick cannot afford is queued for the start of a later tick,
            // where the queue runs before new work, so a busy budget delays the leak but never starves it.
            int reserve = 2 * ScanBudget.rayCost(RANGE + target.getBbHeight() + 1.0D);
            if (ScanBudget.tryReserve(reserve)) {
                give(level, pos, centre, target, dose, reserve);
            } else {
                java.util.UUID id = target.getUUID();
                var dimension = level.dimension();
                ScanBudget.defer(reserve, dimension, () -> {
                    var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                    ServerLevel now = server == null ? null : server.getLevel(dimension);
                    if (now != null && now.getEntity(id) instanceof LivingEntity found && WeaveDose.canReceive(found)
                            && found.distanceToSqr(centre) <= RANGE * RANGE) {
                        give(now, pos, centre, found, dose, reserve);
                    } else {
                        ScanBudget.settle(reserve, 0);
                    }
                }, () -> {});
            }
        }
    }

    private static void give(ServerLevel level, BlockPos pos, Vec3 centre, LivingEntity target, int dose, int reserve) {
        long before = NuclearBridge.rayReads();
        double given = dose * NuclearBridge.shieldFactor(level, centre, target, pos);
        ScanBudget.settle(reserve, (int) (NuclearBridge.rayReads() - before));
        if (given >= 1.0D) {
            WeaveDose.contagion(target, given, TICKS, WeaveDose.Source.VEYRITE);
        }
    }
}
