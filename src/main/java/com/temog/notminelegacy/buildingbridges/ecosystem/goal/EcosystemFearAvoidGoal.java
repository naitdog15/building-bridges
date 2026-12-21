package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Species-agnostic consumer of {@link EcosystemSpec#fears} for the default
 * {@link EcosystemSpec#RESPONSE_FLEE} reaction: {@code self} paths away from any nearby entity
 * its own ecosystem spec lists as a fear, using vanilla's own {@link AvoidEntityGoal} rather
 * than a hand-rolled flee implementation.
 *
 * <p>Mirrors {@code AMCatfishBridgeMixin}'s inline {@code AvoidEntityGoal} construction — the
 * only other consumer of {@link EcosystemSpec#isFear} in the codebase today — but promoted to a
 * standalone, reusable {@code goal} class (like {@link EcosystemThreatTargetGoal} for {@code
 * threats}) instead of a one-off per-species mixin, so any mob's {@code registerGoals} can add
 * it with a single {@code new} call.
 *
 * <p><b>Deliberately a no-op for withdraw/armor/stand mobs.</b> {@link EcosystemSpec#fears} is
 * shared data consumed by more than one reaction: {@link EcosystemSpec#RESPONSE_WITHDRAW} and
 * {@link EcosystemSpec#RESPONSE_ARMOR} mobs (Naturalist's Tortoise, AM's Terrapin) shell up in
 * place instead of running, via their own native mixins driven by {@code
 * EcosystemWithdrawSupport#hasFearedNeighbor} — see that class's javadoc for why a shared
 * withdraw {@code Goal} doesn't exist and each species wires its own mechanism. This goal's
 * avoid-predicate re-checks {@link EcosystemSpec#defenseResponse} itself and only ever matches
 * {@link EcosystemSpec#RESPONSE_FLEE} (today's default/implied response), so it is safe to
 * attach broadly across many mob types without needing every call site to first check which
 * defense_response a given species declared — attaching this to a withdraw/armor/stand mob
 * simply never finds a candidate and costs nothing beyond the AABB scan {@link AvoidEntityGoal}
 * itself already performs.
 *
 * <p>Safe to attach to ANY mob, including ones with no ecosystem spec at all: the predicate's
 * first check is a cheap {@code null} guard (no spec loaded for this mob type, or spec loaded
 * but {@code fears} doesn't list the candidate) before anything else is evaluated — mirroring
 * {@link EcosystemThreatTargetGoal}'s own null-spec handling in {@code isEcosystemThreat}.
 *
 * <p><b>Juvenile-prey exclusion.</b> {@link EcosystemSpec#fears} and {@link
 * EcosystemSpec#juvenilePrey} are allowed to share an entity type by design (shoebill.json's own
 * doc: an adult crocodilian is feared, its baby is hunted — "that age asymmetry is intentional and
 * real"). Left unguarded, this goal's type-only predicate would otherwise make a mob flee the very
 * babies its own juvenile-prey hunting goal is trying to catch. The predicate below excludes a
 * candidate when it {@code isBaby()} AND the mob's own spec lists that type in {@code
 * juvenilePrey} — a no-op for every species (the overwhelming majority) that never lists the same
 * type in both sets.
 *
 * <p>{@link EcosystemLoader#get(ResourceLocation)} is re-invoked on every single candidate
 * check rather than cached on the instance, so a datapack reload (new fears, or a
 * defense_response flip) takes effect immediately with no stale {@link EcosystemSpec} surviving
 * across the reload — same policy as every other consumer in this package.
 */
public class EcosystemFearAvoidGoal extends AvoidEntityGoal<LivingEntity> {

    /** Resolved once — the mob's own {@code EntityType} id never changes across reloads. */
    @Nullable
    private final ResourceLocation mobTypeId;

    public EcosystemFearAvoidGoal(PathfinderMob mob, double maxDist, double walkSpeedModifier,
                                   double sprintSpeedModifier) {
        this(mob, maxDist, walkSpeedModifier, sprintSpeedModifier,
                ForgeRegistries.ENTITY_TYPES.getKey(mob.getType()));
    }

    /**
     * Private delegate constructor — exists solely so the already-resolved {@code resolvedTypeId}
     * can be captured by the avoid-predicate handed to {@link AvoidEntityGoal}'s own constructor.
     * Java forbids a lambda created inside an explicit {@code super(...)} call from touching
     * {@code this.mobTypeId} (the field isn't assigned until after {@code super(...)} returns),
     * so the id is threaded through as a plain constructor parameter instead — captured by the
     * lambda exactly like any other effectively-final local.
     */
    private EcosystemFearAvoidGoal(PathfinderMob mob, double maxDist, double walkSpeedModifier,
                                    double sprintSpeedModifier, @Nullable ResourceLocation resolvedTypeId) {
        super(mob, LivingEntity.class, (float) maxDist, walkSpeedModifier, sprintSpeedModifier,
                candidate -> {
                    EcosystemSpec spec = resolvedTypeId != null ? EcosystemLoader.get(resolvedTypeId) : null;
                    if (spec == null
                            || !spec.isFear(candidate.getType())
                            || !EcosystemSpec.RESPONSE_FLEE.equals(spec.defenseResponse)) {
                        return false;
                    }
                    // See "Juvenile-prey exclusion" above — never flee a baby of a type this
                    // mob is itself hunting as juvenile_prey.
                    return !(candidate.isBaby() && spec.isJuvenilePrey(candidate.getType()));
                });
        this.mobTypeId = resolvedTypeId;
    }

    // A tamed/sitting CAC pet never runs ecosystem fear behaviour.
    @Override
    public boolean canUse() {
        return !EcosystemTameGuard.mustNotAct(this.mob) && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        // Loader returns null when the engine master switch is off, so an active flee ends promptly.
        return !EcosystemTameGuard.mustNotAct(this.mob)
                && mobTypeId != null && EcosystemLoader.get(mobTypeId) != null
                && super.canContinueToUse();
    }

    @Override
    public void stop() {
        super.stop();
        this.mob.getNavigation().stop();
    }
}
