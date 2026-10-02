package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Species-agnostic consumer of {@link EcosystemSpec#youngThreats}: {@code self} aggros a
 * young_threats-listed species on sight, but ONLY while a same-type baby (this mob's own
 * species' young) is within {@link #calfScanRadius} — protective-parent behaviour.
 *
 * <p>Generalises the hand-written {@code AMElephantCalfDefenseGoal}/{@code
 * AMRhinocerosCalfDefenseGoal} pair for species that don't need those bridges' extra machinery
 * (charge state, sleep, trusted-player lists) — just "widen aggro to the young_threats roster
 * while a cub is nearby", exactly like {@link EcosystemThreatTargetGoal} already generalises the
 * plain {@code threats} field. A species with a bespoke bridge (elephant, rhino) should keep
 * using its own dedicated goal instead of this one.
 *
 * <p>{@code canUse()}/candidate order, cheapest first: adult-only (a cub can't guard cubs) and
 * the young_threats species check both come before the calf-presence scan, so the (comparatively
 * expensive) nearby-baby lookup only runs for candidates that already qualify as a young-threat.
 *
 * <p>No player-trust concept here (unlike the elephant/rhino bridges) — this goal only ever
 * matches {@link EcosystemSpec#youngThreats}' declared {@code EntityType}s, which can never
 * include {@code minecraft:player} (every player shares one {@code EntityType}). Species that
 * also want an untrusted-player reaction need their own bridge, same as elephant/rhino.
 */
public class EcosystemYoungThreatTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {

    /** Resolved once — the mob's own {@code EntityType} id never changes across reloads. */
    @Nullable
    private final ResourceLocation mobTypeId;

    /**
     * Real block-radius search distance for young-threat candidates, honoured via the
     * {@link #getFollowDistance()} override below (NOT the constructor's {@code randomInterval}
     * slot).
     */
    private final int scanRange;

    /** How far to look for a same-type baby before this goal engages at all. */
    private final double calfScanRadius;

    @SuppressWarnings("removal")
    public EcosystemYoungThreatTargetGoal(PathfinderMob mob, int scanRange, double calfScanRadius) {
        // randomInterval=10 matches EcosystemThreatTargetGoal's own reroll cadence.
        super(mob, LivingEntity.class, 10, true, false, null);
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.scanRange = scanRange;
        this.calfScanRadius = calfScanRadius;
        // NearestAttackableTargetGoal's own constructor bakes targetConditions.range(...) from
        // getFollowDistance() BEFORE this.scanRange is assigned (see EcosystemThreatTargetGoal's
        // identical constructor-ordering comment) — re-apply now that it holds the real value.
        this.targetConditions.range(scanRange);
        this.targetConditions.selector(this::isYoungThreatCandidate);
    }

    @Override
    protected double getFollowDistance() {
        return scanRange;
    }

    /**
     * Threat-species + adult-gate check, re-derived from data on every candidate (no cached
     * {@link EcosystemSpec} reference survives a datapack reload). Only once a candidate passes
     * both cheap checks does it fall through to the nearby-baby scan.
     */
    private boolean isYoungThreatCandidate(LivingEntity target) {
        if (EcosystemTameGuard.isProtectedPet(target)) return false; // never aggro a tamed CAC pet
        if (this.mob.isBaby()) return false; // a cub doesn't guard cubs
        EcosystemSpec spec = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        if (spec == null || !spec.isYoungThreat(target.getType())) return false;
        return hasNearbyOwnYoung();
    }

    /**
     * True if a baby of this mob's own {@code EntityType} is within {@link #calfScanRadius} —
     * mirrors the Stage 1 scan in {@code AMRhinocerosCalfDefenseGoal}/{@code
     * AMElephantCalfDefenseGoal} (same bounding-box inflate shape).
     */
    private boolean hasNearbyOwnYoung() {
        if (!(this.mob.level() instanceof ServerLevel sl)) return false;
        EntityType<?> ownType = this.mob.getType();
        return !sl.getEntitiesOfClass(LivingEntity.class,
                this.mob.getBoundingBox().inflate(calfScanRadius, 6.0, calfScanRadius),
                e -> e.isBaby() && e.getType() == ownType
        ).isEmpty();
    }
}
