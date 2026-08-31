package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.List;

/**
 * Herd mutual defense: an adult rhino with no fight of its own joins a herd-mate's existing
 * fight when that herd-mate is within {@link #HERD_RADIUS} blocks.
 *
 * <p>Fires only when this rhino has no target and isn't already mid-charge — it never
 * interrupts anything, it only fills an idle rhino's target selector so the whole cluster
 * responds together rather than one member fighting alone while its herd looks on.
 *
 * <h3>Young never join</h3>
 * {@link #canUse()} short-circuits on {@code rhino.isBaby()} — calves never acquire a combat
 * target through this (or any other) target goal; only adults assist.
 *
 * <h3>Range / trust</h3>
 * "Within 7 blocks of the respective (already-fighting) rhino" — scanned symmetrically from
 * this rhino's own bounding box, since distance is the same either direction. A herd-mate's
 * target is only adopted if it isn't a player THIS rhino specifically trusts (mirrors every
 * other targeting path's trusted-player exclusion) and passes the standard attack conditions.
 *
 * <h3>Leash reuse</h3>
 * An assisted target is set via the ordinary {@code rhino.setTarget(...)} path, so it is
 * automatically subject to the SAME pursuit-range/time watchdog as every other target
 * acquisition (see {@code AMRhinocerosBridgeMixin.bb$tickTargetWatchdog}) — no separate cap
 * needed here.
 */
public class AMRhinocerosHerdAssistGoal extends TargetGoal {

    private static final double HERD_RADIUS   = 7.0;
    private static final int    SCAN_INTERVAL = 20;

    private final EntityRhinoceros rhino;
    private final IRhinocerosBridge bridge;

    private LivingEntity assistTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMRhinocerosHerdAssistGoal(EntityRhinoceros rhino) {
        super(rhino, true);
        this.rhino  = rhino;
        this.bridge = (IRhinocerosBridge) rhino;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        if (rhino.isBaby()) return false;                              // young shouldn't be attacking
        if (rhino.getTarget() != null) return false;                   // already has its own fight
        if (bridge.buildingbridges$isCharging()
                || bridge.buildingbridges$isPreparing()
                || bridge.buildingbridges$isStunned()) return false;
        if (!(rhino.level() instanceof ServerLevel sl)) return false;

        List<EntityRhinoceros> herd = sl.getEntitiesOfClass(EntityRhinoceros.class,
            rhino.getBoundingBox().inflate(HERD_RADIUS),
            other -> other != rhino && !other.isBaby() && other.isAlive()
                && other.getType() == rhino.getType()
                && other.getTarget() != null && other.getTarget().isAlive());

        LivingEntity found = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (EntityRhinoceros mate : herd) {
            LivingEntity candidate = mate.getTarget();
            if (candidate instanceof Player p && bridge.buildingbridges$isTrustedPlayer(p)) continue;
            if (!this.canAttack(candidate, TargetingConditions.DEFAULT)) continue;
            double d = rhino.distanceToSqr(mate);
            if (d < bestDistSqr) {
                bestDistSqr = d;
                found = candidate;
            }
        }

        assistTarget = found;
        return found != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — same rationale as
    // AMRhinocerosThreatGoal/AMRhinocerosCalfDefenseGoal: inheriting TargetGoal's own
    // canContinueToUse() lets the assisted target persist through wind-up + charge instead of
    // being nulled ~2 ticks after start() by TargetGoal.stop(). The pursuit watchdog in
    // AMRhinocerosBridgeMixin is what actually bounds how long/far this can run.

    @Override
    public void start() {
        rhino.setTarget(assistTarget);
        bridge.buildingbridges$setWakeLock(IRhinocerosBridge.WAKE_LOCK_TICKS);
        assistTarget = null;
        super.start();
    }
}
