package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Wires {@code data/buildingbridges/ecosystem/kangaroo.json}'s {@code young_threats} list
 * (wolf, maned wolf, fox, tasmanian devil, dropbear) to a real reaction: an adult kangaroo boxes
 * off the nearest listed ground predator when a joey (baby {@code alexsmobs:kangaroo}) is nearby.
 * Previously dead data — {@code isYoungThreat}/{@code youngThreats} had no consumer for this
 * species (only the elephant/rhino calf-defense goals read it).
 *
 * <p>Deliberately scoped to ONLY the ecosystem {@code young_threats} set — unlike
 * {@code AMElephantCalfDefenseGoal}/{@code AMRhinocerosCalfDefenseGoal} this does NOT also widen
 * to untrusted players. The JSON's own {@code young_threats_note} is explicit that this models
 * "a large male boxing a ground predator off a joey" scoped to small ground canids/marsupials
 * that snatch joeys, and separately that "real kangaroos are weak parental defenders" — nothing
 * in that note extends to confronting people the way the megaherbivores do.
 *
 * <p>Fire-and-forget target acquisition only: AM's own native {@code KangarooAIMelee}
 * (registerGoals goalSelector priority 1, a plain {@code MeleeAttackGoal} subclass) already
 * approaches and lands the ANIMATION_KICK/ANIMATION_PUNCH_L/ANIMATION_PUNCH_R retaliation the
 * instant {@code getTarget()} is non-null — nothing else needs to change here.
 *
 * <p>Two-stage scan, mirroring the elephant/rhino calf-defense goals:
 * <ol>
 *   <li>Check if any baby {@code alexsmobs:kangaroo} is within {@link #JOEY_SCAN_RADIUS}. If
 *       none, return false immediately — no expensive second scan.</li>
 *   <li>Scan {@link #JOEY_DEFENSE_RADIUS} for entities on the {@code young_threats} list.</li>
 * </ol>
 */
public class AMKangarooJoeyDefenseGoal extends TargetGoal {

    private static final double JOEY_SCAN_RADIUS    = 20.0;
    private static final double JOEY_DEFENSE_RADIUS = 24.0;
    private static final int    SCAN_INTERVAL       = 20;

    private final Mob kangaroo;
    private final ResourceLocation kangarooTypeId;

    private LivingEntity defenseTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMKangarooJoeyDefenseGoal(Mob kangaroo) {
        super(kangaroo, true);
        this.kangaroo       = kangaroo;
        this.kangarooTypeId = ForgeRegistries.ENTITY_TYPES.getKey(kangaroo.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        if (kangaroo.isBaby()) return false; // joeys don't defend joeys
        if (!(kangaroo.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = kangarooTypeId != null ? EcosystemLoader.get(kangarooTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        // Stage 1 — is there a joey nearby to protect?
        EntityType<?> ownType = kangaroo.getType();
        boolean joeyNearby = !sl.getEntitiesOfClass(LivingEntity.class,
            kangaroo.getBoundingBox().inflate(JOEY_SCAN_RADIUS, 6.0, JOEY_SCAN_RADIUS),
            joey -> joey.isBaby() && joey.getType() == ownType
        ).isEmpty();
        if (!joeyNearby) return false;

        // Stage 2 — is there a joey-threat nearby?
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            kangaroo.getBoundingBox().inflate(JOEY_DEFENSE_RADIUS, 5.0, JOEY_DEFENSE_RADIUS),
            e -> e.isAlive() && e != kangaroo && spec.isYoungThreat(e.getType()));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = kangaroo.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        defenseTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — inherits TargetGoal's own, so
    // the acquired joey-threat persists through the fight instead of being nulled a couple of
    // ticks after start() by TargetGoal.stop() (same reasoning as the elephant/rhino goals).

    @Override
    public void start() {
        kangaroo.setTarget(defenseTarget);
        defenseTarget = null;
        super.start();
    }
}
