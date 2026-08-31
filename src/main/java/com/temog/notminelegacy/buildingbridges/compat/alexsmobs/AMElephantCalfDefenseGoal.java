package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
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
 * Broadens elephant aggression when a calf (baby elephant) is nearby.
 *
 * <p>Elephant herds are famously protective of their young — matriarchs and other adults will
 * charge off predators, scavengers, and even people they don't trust that they'd otherwise
 * ignore, the instant a calf is in danger.
 *
 * <p>Gated to {@code !isBaby()} only — every adult defends, matching {@code
 * AMRhinocerosCalfDefenseGoal}'s parity and per explicit user feedback ("make them more
 * protective of the young_threat tag") after observing a herd with no tusked adult nearby
 * simply do nothing while its calf was bitten. This deliberately widens past AM's own native
 * combat rule (see {@code EntityElephant}'s overridden {@code HurtByTargetGoal}/{@code
 * PanicGoal}, which only let tusked adults retaliate to being hit themselves) for the
 * calf-defense case specifically — AM's own vanilla-registered {@code MeleeAttackGoal} (goalSelector
 * priority 2, not tusked-gated) and {@code doHurtTarget}'s stomp/fling override (also not
 * tusked-gated — only the long-range charge wind-up at priority-2 tick time is) both already work
 * for a tuskless adult once it has a target; the only thing missing was ever giving it one. A
 * tuskless guardian that was never itself hit has no competing native {@code PanicGoal} (which
 * requires {@code shouldPanic()} — the entity having been hurt itself) to race against, so this
 * doesn't reintroduce the goal-priority-tie risk that motivated the original tusked-only gate.
 * Calves still flee/shelter regardless ({@link AMElephantCalfShelterGoal}).
 *
 * <p>Two-stage scan, mirroring the rhino's calf-defense goal:
 * <ol>
 *   <li>Check if any baby {@code alexsmobs:elephant} is within {@link #CALF_SCAN_RADIUS}. If
 *       none, return false immediately — no expensive second scan.</li>
 *   <li>Scan {@link #CALF_DEFENSE_RADIUS} for entities on the {@code young_threats} list from
 *       {@code data/buildingbridges/ecosystem/elephant.json} (predators, zombies, skeletons)
 *       OR any player this elephant doesn't own ({@link IElephantBridge#buildingbridges$isYoungThreat}
 *       — players can't be listed in the ecosystem JSON since every player shares one
 *       {@code EntityType}).</li>
 * </ol>
 *
 * <p>Fire-and-forget: sets the target once; AM's own charge/melee tick logic in
 * {@code EntityElephant} handles the rest (charge wind-up for tusked adults with a target at
 * range, stomp/fling once in melee reach — both work for tuskless adults too, minus the
 * long-range charge wind-up). Runs every 20 ticks (~1 s, tightened from the original 40 for a
 * snappier proactive reaction) — still less frequent than an always-on threat goal since calves
 * nearby is a rarer, more situational condition.
 */
public class AMElephantCalfDefenseGoal extends TargetGoal {

    private static final double CALF_SCAN_RADIUS    = 20.0;
    private static final double CALF_DEFENSE_RADIUS = 24.0;
    private static final int    SCAN_INTERVAL       = 20;

    private final EntityElephant elephant;
    private final IElephantBridge bridge;
    private final ResourceLocation elephantTypeId;

    private LivingEntity defenseTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMElephantCalfDefenseGoal(EntityElephant elephant) {
        super(elephant, true);
        this.elephant       = elephant;
        this.bridge         = (IElephantBridge) elephant;
        this.elephantTypeId = ForgeRegistries.ENTITY_TYPES.getKey(elephant.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        // Any non-baby adult defends (tusked or not) — see the class doc for why this is safe
        // to widen past AM's own tusked-only self-defense rule.
        if (elephant.isBaby()) return false;
        if (!(elephant.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = elephantTypeId != null ? EcosystemLoader.get(elephantTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        // Stage 1 — is there a calf nearby to protect?
        EntityType<?> ownType = elephant.getType();
        boolean calfNearby = !sl.getEntitiesOfClass(EntityElephant.class,
            elephant.getBoundingBox().inflate(CALF_SCAN_RADIUS, 6.0, CALF_SCAN_RADIUS),
            calf -> calf.isBaby() && calf.getType() == ownType
        ).isEmpty();
        if (!calfNearby) return false;

        // Stage 2 — is there a calf-threat nearby?
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            elephant.getBoundingBox().inflate(CALF_DEFENSE_RADIUS, 5.0, CALF_DEFENSE_RADIUS),
            e -> e.isAlive() && e != elephant && bridge.buildingbridges$isYoungThreat(e, spec));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = elephant.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        defenseTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — we inherit
    // TargetGoal.canContinueToUse() so the acquired calf-threat persists through the charge
    // instead of being nulled a couple of ticks after start() by TargetGoal.stop().

    @Override
    public void start() {
        elephant.setTarget(defenseTarget);
        defenseTarget = null;
        super.start();
    }
}
