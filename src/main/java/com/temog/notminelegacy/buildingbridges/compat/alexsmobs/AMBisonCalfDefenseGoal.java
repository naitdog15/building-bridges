package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityBison;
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
 * Broadens bison aggression when a calf (baby bison) is nearby.
 *
 * <p>Bison herds are protective of their young — an adult will turn on a wolf, bear, big cat,
 * tasmanian devil, or dropbear (this species' own {@code young_threats} list) that it would
 * otherwise ignore, the instant a calf is in danger. AM's native {@code EntityBison} has no such
 * reaction at all: its only {@code targetSelector} goals are {@code AIAttackNearPlayers}
 * (player-only, 3-block follow range) and {@code AnimalAIHurtByTargetNotBaby} (self-defense
 * only) — see {@code data/buildingbridges/ecosystem/bison.json}'s own
 * {@code young_threats_note}/{@code consumer_status} doc, which documented this list as
 * completely unconsumed prior to this goal's addition.
 *
 * <p>Unlike {@code AMRhinocerosCalfDefenseGoal}/{@code AMElephantCalfDefenseGoal}, AM's bison has
 * no owner/trust mechanic (it is never tameable), so there is no per-species bridge interface
 * here — the predicate reads {@link EcosystemSpec#isYoungThreat} directly.
 *
 * <p>Two-stage scan, mirroring the rhino/elephant calf-defense goals:
 * <ol>
 *   <li>Check if any baby {@code alexsmobs:bison} is within {@link #CALF_SCAN_RADIUS}. If none,
 *       return false immediately — no expensive second scan.</li>
 *   <li>Scan {@link #CALF_DEFENSE_RADIUS} for entities on the {@code young_threats} list from
 *       {@code data/buildingbridges/ecosystem/bison.json}.</li>
 * </ol>
 *
 * <p>Fire-and-forget: sets the target once. AM's own tick-driven combat in {@code EntityBison}
 * (native {@code MeleeAttackGoal} chases whatever {@code getTarget()} returns; {@code tick()}
 * handles the charge wind-up at range and the attack/launch once in melee reach) picks the target
 * up and runs with it — the same "just give it a target" approach the elephant goal uses.
 */
public class AMBisonCalfDefenseGoal extends TargetGoal {

    private static final double CALF_SCAN_RADIUS    = 20.0;
    private static final double CALF_DEFENSE_RADIUS = 24.0;
    private static final int    SCAN_INTERVAL       = 20;

    private final EntityBison bison;
    private final ResourceLocation bisonTypeId;

    private LivingEntity defenseTarget;
    private int scanCooldown;

    @SuppressWarnings("removal")
    public AMBisonCalfDefenseGoal(EntityBison bison) {
        super(bison, true);
        this.bison       = bison;
        this.bisonTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bison.getType());
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        if (bison.isBaby()) return false; // calves don't protect calves
        if (!(bison.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = bisonTypeId != null ? EcosystemLoader.get(bisonTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        // Stage 1 — is there a calf nearby to protect?
        EntityType<?> ownType = bison.getType();
        boolean calfNearby = !sl.getEntitiesOfClass(EntityBison.class,
            bison.getBoundingBox().inflate(CALF_SCAN_RADIUS, 6.0, CALF_SCAN_RADIUS),
            calf -> calf.isBaby() && calf.getType() == ownType
        ).isEmpty();
        if (!calfNearby) return false;

        // Stage 2 — is there a calf-threat nearby?
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            bison.getBoundingBox().inflate(CALF_DEFENSE_RADIUS, 5.0, CALF_DEFENSE_RADIUS),
            e -> e.isAlive() && e != bison && spec.isYoungThreat(e.getType()));

        LivingEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bison.distanceToSqr(e);
            if (d < nearestDist && this.canAttack(e, TargetingConditions.DEFAULT)) {
                nearestDist = d;
                nearest = e;
            }
        }

        defenseTarget = nearest;
        return nearest != null;
    }

    // NOTE: canContinueToUse() is deliberately NOT overridden — we inherit TargetGoal's own so
    // the acquired calf-threat persists instead of being nulled a couple of ticks after start()
    // by TargetGoal.stop(). Mirrors AMRhinocerosCalfDefenseGoal/AMElephantCalfDefenseGoal.

    @Override
    public void start() {
        bison.setTarget(defenseTarget);
        defenseTarget = null;
        super.start();
    }
}
