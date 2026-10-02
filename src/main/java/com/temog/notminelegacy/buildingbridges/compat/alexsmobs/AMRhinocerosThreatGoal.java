package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Sight-aggro targeting for AM's EntityRhinoceros — charges apex predators on detection.
 *
 * Reads the "threats" list from data/buildingbridges/ecosystem/rhinoceros.json.
 * Covers: lions, tigers, snow leopards, crocodiles, alligators, komodo dragons,
 * anacondas, drop bears — any predator that would realistically trigger a rhinoceros charge.
 *
 * Rhinos have no "temper" gate — unlike bears, they are always in a defensive state.
 * The only inhibitors are:
 *   - Already charging or stunned (avoid goal thrash during the PrepareCharge sequence)
 *   - No threats in the spec (early-exit before any entity scan)
 *   - Client side (targeting is server-only)
 *
 * Fire-and-forget: sets the target once; AMRhinocerosPrepareChargeGoal takes over.
 * Scan runs every 30 ticks (~1.5 s) at radius 16 blocks — same cadence as the bear threat goal.
 */
public class AMRhinocerosThreatGoal extends TargetGoal {

    private static final double SCAN_RADIUS   = 16.0;
    private static final int    SCAN_INTERVAL = 30;

    private final EntityRhinoceros rhino;
    private final IRhinocerosBridge bridge;
    private final ResourceLocation rhinoTypeId;

    private LivingEntity threatTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMRhinocerosThreatGoal(EntityRhinoceros rhino) {
        super(rhino, true);
        this.rhino      = rhino;
        this.bridge     = (IRhinocerosBridge) rhino;
        this.rhinoTypeId = ForgeRegistries.ENTITY_TYPES.getKey(rhino.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        // Don't interrupt an in-progress charge sequence.
        if (bridge.buildingbridges$isCharging())  return false;
        if (bridge.buildingbridges$isPreparing()) return false;
        if (bridge.buildingbridges$isStunned())   return false;
        if (rhino.isBaby())                        return false;
        if (!(rhino.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = rhinoTypeId != null ? EcosystemLoader.get(rhinoTypeId) : null;
        if (spec == null || spec.threats.isEmpty()) return false;

        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            rhino.getBoundingBox().inflate(SCAN_RADIUS, 4.0, SCAN_RADIUS),
            e -> e.isAlive() && e != rhino && !EcosystemTameGuard.isProtectedPet(e) && spec.isThreat(e.getType()));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = rhino.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        threatTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden. We inherit
    // TargetGoal.canContinueToUse(), which re-affirms mob.getTarget() (alive, within
    // follow-range, seen within unseenMemoryTicks) and calls setTarget(target) each tick.
    // The previous `return false` made the goal stop ~2 ticks after start(), and
    // TargetGoal.stop() then nulled the target the goal had just set — so the charge
    // never got the continuous target it needs. Keeping the inherited behaviour lets the
    // target persist through the whole wind-up + charge; the charge goals still drive the
    // actual movement/attack.

    @Override
    public void start() {
        rhino.setTarget(threatTarget);
        threatTarget = null;
        super.start();
    }
}
