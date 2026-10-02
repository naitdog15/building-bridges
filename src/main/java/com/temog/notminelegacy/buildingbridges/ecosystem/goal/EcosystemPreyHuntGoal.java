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
 * Species-agnostic consumer of {@link EcosystemSpec#isSmallPrey} / {@link EcosystemSpec#isLargePrey}
 * — the generic <b>land-prey hunt goal for NEW vanilla predators only</b>.
 *
 * <p>This is deliberately <b>not</b> a replacement for the many bespoke {@code *PreyMixin} /
 * {@code *PreyGoal} classes already scattered across this codebase (e.g.
 * {@code NaturalistBearPreyMixin} and friends) — those exist for already-modded predators whose
 * hunt behaviour is wired to their own entity classes and already shipped. This class is only
 * meant to be attached, via {@code VanillaEcosystemBehaviorEvents}, to vanilla predators that are
 * newly gaining ecosystem participation in this batch of work (wolves, foxes, etc.) — plain
 * {@code PathfinderMob} instances with no bespoke hunt AI of their own to build on. Retrofitting
 * it onto an existing modded predator that already has a bespoke hunt mixin would be redundant at
 * best and conflicting at worst (duplicate goals competing for the same target slot).
 *
 * <p>Deliberately mod-class-free (only vanilla {@code LivingEntity}/{@code PathfinderMob} types)
 * per the package's constructor-lambda-injection convention — the caller supplies the concrete
 * mob instance and the scan range; every species-specific decision (which entity types count as
 * prey) lives entirely in ecosystem JSON data, re-read on every candidate check so a datapack
 * reload takes effect without a restart — same policy as {@link EcosystemThreatTargetGoal}.
 *
 * <p><b>{@code water_prey} is intentionally excluded</b> from the predicate below — aquatic prey
 * hunting stays the domain of the existing bespoke aquatic-hunt consumers (e.g. the
 * orca/shoebill/hammerhead-shark native goals referenced in {@link EcosystemThreatTargetGoal}'s
 * javadoc); this goal only ever targets {@code small_prey}/{@code large_prey} entries.
 */
public class EcosystemPreyHuntGoal extends NearestAttackableTargetGoal<LivingEntity> {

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
    public EcosystemPreyHuntGoal(PathfinderMob mob, int scanRange) {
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
        this.targetConditions.selector(this::isEcosystemPrey);
    }

    @Override
    protected double getFollowDistance() {
        return scanRange;
    }

    /**
     * Prey predicate, re-derived from data on every candidate rather than cached once, so a
     * datapack reload changes behaviour immediately: no consumer here holds a stale
     * {@code EcosystemSpec} reference across a reload.
     */
    private boolean isEcosystemPrey(LivingEntity target) {
        if (EcosystemTameGuard.isProtectedPet(target)) return false; // never hunt a tamed CAC pet
        EcosystemSpec spec = mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
        return spec != null
                && (spec.isSmallPrey(target.getType()) || spec.isLargePrey(target.getType()))
                && !target.isBaby();
    }
}
