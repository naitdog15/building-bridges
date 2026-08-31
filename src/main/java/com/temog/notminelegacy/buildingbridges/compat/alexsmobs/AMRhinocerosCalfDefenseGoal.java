package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Broadens rhino aggression when a calf (baby rhino) is nearby.
 *
 * Rhino mothers are among the most protective parents in the animal kingdom —
 * they will charge pack hunters, scavengers, and opportunistic predators that
 * they would normally ignore if no offspring were present.
 *
 * Two-stage scan:
 *   1. Check if any baby alexsmobs:rhinoceros is within CALF_SCAN_RADIUS (20 blocks).
 *      If none found, return false immediately — no expensive second scan.
 *   2. Scan CALF_DEFENSE_RADIUS (24 blocks) for entities in the "young_threats" list
 *      from data/buildingbridges/ecosystem/rhinoceros.json (wolves, maned wolves, tasmanian
 *      devils, vultures, caimans, ...) OR any player this rhino doesn't trust
 *      ({@link IRhinocerosBridge#buildingbridges$isYoungThreat}) — a player can't be listed
 *      in the ecosystem JSON since every player shares one {@code EntityType}.
 *
 * Fire-and-forget: sets the target once; AMRhinocerosPrepareChargeGoal handles the rest.
 * Runs every 20 ticks (~1 s, tightened from the original 40 for a snappier proactive reaction,
 * matching the same change on {@code AMElephantCalfDefenseGoal}) — still less frequent than the
 * always-on ThreatGoal since calves nearby is a rarer, more situational condition.
 */
public class AMRhinocerosCalfDefenseGoal extends TargetGoal {

    private static final double CALF_SCAN_RADIUS    = 20.0;
    private static final double CALF_DEFENSE_RADIUS = 24.0;
    private static final int    SCAN_INTERVAL       = 20;

    private final EntityRhinoceros rhino;
    private final IRhinocerosBridge bridge;
    private final ResourceLocation rhinoTypeId;

    private LivingEntity defenseTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMRhinocerosCalfDefenseGoal(EntityRhinoceros rhino) {
        super(rhino, true);
        this.rhino       = rhino;
        this.bridge      = (IRhinocerosBridge) rhino;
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
        if (rhino.isBaby())                        return false; // calves don't protect calves
        if (!(rhino.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = rhinoTypeId != null ? EcosystemLoader.get(rhinoTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        // Stage 1 — is there a calf nearby to protect?
        EntityType<?> ownType = rhino.getType();
        boolean calfNearby = !sl.getEntitiesOfClass(EntityRhinoceros.class,
            rhino.getBoundingBox().inflate(CALF_SCAN_RADIUS, 6.0, CALF_SCAN_RADIUS),
            calf -> calf.isBaby() && calf.getType() == ownType
        ).isEmpty();
        if (!calfNearby) return false;

        // Stage 2 — is there a calf-threat nearby?
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            rhino.getBoundingBox().inflate(CALF_DEFENSE_RADIUS, 5.0, CALF_DEFENSE_RADIUS),
            e -> e.isAlive() && e != rhino && bridge.buildingbridges$isYoungThreat(e, spec));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = rhino.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        defenseTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — we inherit
    // TargetGoal.canContinueToUse() so the acquired calf-threat persists through the
    // wind-up + charge instead of being nulled ~2 ticks after start() by TargetGoal.stop().
    // See AMRhinocerosThreatGoal for the full rationale.

    @Override
    public void start() {
        rhino.setTarget(defenseTarget);
        // Actively defending a calf resets the sleep cycle — a rhino that has just charged off
        // a threat shouldn't doze back off the instant the target clears.
        bridge.buildingbridges$setWakeLock(IRhinocerosBridge.WAKE_LOCK_TICKS);
        defenseTarget = null;
        super.start();
    }
}
