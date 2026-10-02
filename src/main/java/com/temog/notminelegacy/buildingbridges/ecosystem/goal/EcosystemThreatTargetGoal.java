package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Species-agnostic consumer of {@link EcosystemSpec#threats} (plain unconditional entries)
 * and {@link EcosystemSpec#getThreatCondition} (object-form qualified entries, e.g. hippo
 * territoriality gated on the target being in water — see the {@code target_in_water}
 * javadoc on {@link EcosystemSpec.ThreatCondition}).
 *
 * <p>Deliberately mod-class-free (only vanilla {@code LivingEntity}/{@code PathfinderMob}
 * types) per the package's constructor-lambda-injection convention — the caller supplies the
 * concrete mob instance and the scan range; every species-specific decision (which entity
 * types count as threats, whether a qualifier applies) lives entirely in ecosystem JSON data,
 * re-read on every candidate check so a datapack reload takes effect without a restart —
 * same policy as {@code AMElephantEcosystemForageGoal#targets()}.
 *
 * <p>NOT a drop-in replacement for every species with native threat AI: alexsmobs:orca,
 * alexsmobs:shoebill and alexsmobs:hammerhead_shark already have their own equivalent native
 * goals (juvenile_prey / wounded_prey, not the {@code threats} field this class reads), so
 * they never need this class in the first place — nothing here overlaps them.
 */
public class EcosystemThreatTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {

    /** Resolved once — the mob's own {@code EntityType} id never changes across reloads. */
    @Nullable
    private final ResourceLocation mobTypeId;

    /**
     * Real block-radius search distance, honoured via the {@link #getFollowDistance()}
     * override below (NOT the constructor's {@code randomInterval} slot, which governs how
     * often a target-less mob rerolls the scan, not how far it can see).
     */
    private final int scanRange;

    @SuppressWarnings("removal")
    public EcosystemThreatTargetGoal(PathfinderMob mob, int scanRange) {
        // randomInterval=10 matches the repo's existing threat/prey goals (NaturalistBearPreyMixin)
        // — an arbitrary-but-consistent ~10-tick average reroll cadence while target-less.
        super(mob, LivingEntity.class, 10, true, false, null);
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.scanRange = scanRange;
        // NearestAttackableTargetGoal's own constructor bakes targetConditions.range(...) from
        // getFollowDistance() BEFORE this.scanRange is assigned — Java runs the super() call
        // (and any virtual dispatch inside it, which resolves to OUR override below) prior to
        // any of this subclass's field initializers, so that first bake would otherwise use the
        // int-default 0 and silently reject every candidate. TargetingConditions#range mutates
        // in place and returns `this` (it is not copy-on-write), so re-applying it here with the
        // now-valid scanRange fixes the one bad bake; every later per-tick findTarget() call
        // re-invokes getFollowDistance() directly and already sees the correct value.
        this.targetConditions.range(scanRange);
        this.targetConditions.selector(this::isEcosystemThreat);
    }

    @Override
    protected double getFollowDistance() {
        return scanRange;
    }

    /**
     * Threat predicate, re-derived from data on every candidate rather than cached once, so a
     * datapack reload changes behaviour immediately: no consumer here holds a stale
     * {@code EcosystemSpec} reference across a reload.
     *
     * <p>{@code mob.isBaby()} is checked first (cheapest possible reject) before touching the
     * loader at all — juveniles never inherit adult sight-aggro regardless of species data.
     */
    private boolean isEcosystemThreat(LivingEntity target) {
        if (EcosystemTameGuard.isProtectedPet(target)) return false; // never aggro a tamed CAC pet
        if (this.mob.isBaby()) return false;
        EcosystemSpec spec = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        if (spec == null || !spec.isThreat(target.getType())) return false;

        EcosystemSpec.ThreatCondition condition = spec.getThreatCondition(target.getType());
        if (condition == null) return true; // plain-string entry — unconditional sight-aggro (today's meaning)

        if (EcosystemSpec.ThreatCondition.TARGET_IN_WATER.equals(condition.condition)) {
            double rangeSq = (double) condition.range * (double) condition.range;
            return target.isInWater() && this.mob.distanceToSqr(target) <= rangeSq;
        }

        // Fail CLOSED on any condition string this consumer doesn't recognise yet — a typo or
        // a future qualifier must never silently widen into unconditional aggro.
        return false;
    }
}
