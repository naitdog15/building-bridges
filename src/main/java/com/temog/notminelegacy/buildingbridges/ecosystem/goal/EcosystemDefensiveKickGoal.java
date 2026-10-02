package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Species-agnostic one-shot defensive melee counter for cornered prey, consuming
 * {@link EcosystemSpec.DefensiveKick} ({@code defensive_kick} in the ecosystem JSON).
 *
 * <p>Lives in the mod-import-free {@code ecosystem.goal} package (unlike the AM/Naturalist
 * goal classes under {@code compat/}) because zebra and giraffe are the first two consumers
 * and share zero AI infrastructure beyond both being ground {@link PathfinderMob}s — nothing
 * here needs either mod's own classes. The attach site (a per-mod
 * {@code EntityJoinLevelEvent} handler, added by the orchestrator) passes an optional
 * {@code kickCue} so a species can piggyback on a native visual (zebra's
 * {@code AbstractHorse#makeMad()} rear-up + angry-sound combo) without this class knowing
 * {@code AbstractHorse} exists — giraffe has no equivalent native cue and simply passes
 * {@code null}.
 *
 * <p><b>Concurrency, not exclusivity.</b> {@link #setFlags} claims
 * {@link EnumSet#noneOf(Class)} — no {@code MOVE}, no {@code LOOK} — so this goal never
 * competes with (and never gets starved by) the flee goals it's meant to run alongside
 * (zebra's {@code PanicGoal}/{@code RunAroundLikeCrazyGoal}, giraffe's {@code BigPanicGoal},
 * both {@code MOVE}-only). This is the {@code defensive_kick.pursue: false} contract from the
 * data: the mob kicks whatever wandered into range WHILE fleeing and never stops, turns to
 * fight, or chases — there is deliberately no {@code setTarget()} or
 * {@code navigation.moveTo()} call anywhere in this class. The one-shot semantics follow from
 * that: this is a reflexive strike as a threat closes the gap, not a combat stance.
 *
 * <p><b>Why {@code target.hurt(...)} and never {@code doHurtTarget(...)}.</b> Neither
 * {@code AbstractHorse} nor {@code Giraffe} (nor their {@code Mob}/{@code Animal} ancestors)
 * register {@code Attributes.ATTACK_DAMAGE} — {@code Mob.createMobAttributes()} only adds
 * {@code FOLLOW_RANGE}/{@code ATTACK_KNOCKBACK}, and neither species' own
 * {@code createAttributes()} adds it back. {@code Mob.doHurtTarget} unconditionally reads
 * that attribute via {@code AttributeMap.getValue}, which throws {@code IllegalArgumentException}
 * on an unregistered attribute. The JSON's own {@code damage}/{@code knockback} floats are
 * applied directly instead, exactly like {@code AMCaimanPlainBiteGoal} already does for its
 * own hand-fed damage value.
 *
 * <p><b>Reach heuristic.</b> Neither ancestor exposes a melee-reach attribute or override, so
 * reach is the same bounding-box-sum-plus-constant approximation
 * {@code AMCaimanPlainBiteGoal.tick()} already uses for its own attribute-less bite —
 * {@code (mob.getBbWidth() + target.getBbWidth()) / 2 + 1.0} — plus a same-Y-band check so a
 * kick can't land on something floating well above or below hoof height even if it is
 * horizontally adjacent (a bird gliding overhead, a fish in a ravine pool).
 *
 * <p><b>{@code targets} dispatch.</b> {@link EcosystemSpec.DefensiveKick#targets} is a bare
 * string with no generic name-to-set resolver anywhere in {@code EcosystemSpec}/
 * {@code EcosystemLoader} (by design — only one value exists in data today). This goal
 * therefore hardcodes the single {@code "fears"} branch and no-ops on anything else, so a
 * future {@code targets} value doesn't silently misfire against the wrong relationship set.
 */
public class EcosystemDefensiveKickGoal extends Goal {

    /** Only value {@code defensive_kick.targets} carries in data today; see class javadoc. */
    private static final String TARGETS_FEARS = "fears";

    /** Constant term of the bounding-box-sum reach heuristic (see class javadoc). */
    private static final double REACH_PAD = 1.0D;

    /**
     * Generous outer scan radius used only to gather AABB-search candidates before the exact
     * per-candidate {@link #withinKickReach} filter runs — deliberately looser than any real
     * kick reach so no legitimate target is culled by the coarse search box itself.
     */
    private static final double SCAN_PAD = 4.0D;

    private final PathfinderMob mob;

    /** Fired only on a landed kick (hurt() returned true); null for species with no native cue. */
    @Nullable
    private final Runnable kickCue;

    /** Resolved once at construction; re-used every {@link #spec()} call as the loader key. */
    @Nullable
    private final ResourceLocation mobTypeId;

    /** mob.tickCount gate set from defensive_kick.cooldown_ticks after each landed or whiffed kick. */
    private int kickCooldownUntil = 0;

    /** Target found by {@link #canUse()}, consumed and cleared by {@link #start()} the same tick. */
    @Nullable
    private LivingEntity pendingTarget;

    public EcosystemDefensiveKickGoal(PathfinderMob mob, @Nullable Runnable kickCue) {
        this.mob = mob;
        this.kickCue = kickCue;
        this.mobTypeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        // No MOVE, no LOOK — see class javadoc on why this must run concurrently with flee goals.
        this.setFlags(EnumSet.noneOf(Goal.Flag.class));
    }

    /**
     * Re-fetched every call rather than cached on the instance — the ecosystem loader re-parses
     * all specs on every datapack reload, and a cached reference would silently keep serving a
     * stale (or since-deleted) {@link EcosystemSpec}.
     */
    @Nullable
    private EcosystemSpec spec() {
        return mobTypeId != null ? EcosystemLoader.get(mobTypeId) : null;
    }

    @Override
    public boolean canUse() {
        // Cubs/foals never kick — temperless/defenseless-young is the same policy the bear
        // system already applies to its own baby gates, and matches "cornered prey" reading
        // naturally as an adult behaviour anyway.
        if (mob.isBaby()) return false;

        EcosystemSpec spec = spec();
        EcosystemSpec.DefensiveKick kick = spec != null ? spec.defensiveKick : null;
        if (kick == null) return false;
        if (!TARGETS_FEARS.equals(kick.targets)) return false;
        if (mob.tickCount < kickCooldownUntil) return false;

        pendingTarget = findKickTarget(spec);
        return pendingTarget != null;
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot: the entire strike happens in start(); there is nothing to sustain across
        // ticks, and returning false immediately lets the goal re-arm on the very next tick
        // canUse() finds a fresh target (cooldown permitting) rather than holding the slot.
        return false;
    }

    @Override
    public void start() {
        LivingEntity target = pendingTarget;
        pendingTarget = null;
        if (target == null || !target.isAlive()) return;

        // Re-fetch rather than trust the canUse() snapshot — a datapack reload could have
        // dropped or altered the section in between; null here is a clean no-op, not a crash.
        EcosystemSpec spec = spec();
        EcosystemSpec.DefensiveKick kick = spec != null ? spec.defensiveKick : null;
        if (kick == null) return;
        if (!withinKickReach(target)) return; // target may have moved out of reach since canUse()

        mob.getLookControl().setLookAt(target);

        boolean landed = target.hurt(mob.damageSources().mobAttack(mob), kick.damage);
        if (landed) {
            // Push the target further along the mob-to-target line (away from the mob).
            // LivingEntity#knockback displaces the receiver by -normalize(ratioX, ratioZ), so
            // the ratio pair passed in must be the *negated* mob-to-target vector for the
            // resulting displacement to point outward — mirrors the sign Mob.doHurtTarget
            // itself uses (attacker-facing vector negated relative to knockback's convention).
            double dx = target.getX() - mob.getX();
            double dz = target.getZ() - mob.getZ();
            target.knockback(kick.knockback, -dx, -dz);
            if (kickCue != null) kickCue.run();
        }

        kickCooldownUntil = mob.tickCount + Math.max(0, kick.cooldownTicks);
    }

    /** Nearest in-reach fear-list target within a coarse AABB scan, or null if none qualify. */
    @Nullable
    private LivingEntity findKickTarget(EcosystemSpec spec) {
        List<LivingEntity> nearby = mob.level().getEntitiesOfClass(LivingEntity.class,
                mob.getBoundingBox().inflate(SCAN_PAD),
                candidate -> candidate != mob && candidate.isAlive() && !EcosystemTameGuard.isProtectedPet(candidate) && spec.isFear(candidate.getType()));

        LivingEntity closest = null;
        double closestDistSqr = Double.MAX_VALUE;
        for (LivingEntity candidate : nearby) {
            if (!withinKickReach(candidate)) continue;
            double distSqr = mob.distanceToSqr(candidate);
            if (distSqr < closestDistSqr) {
                closest = candidate;
                closestDistSqr = distSqr;
            }
        }
        return closest;
    }

    /**
     * Bounding-box-sum-plus-constant reach (see class javadoc) plus a same-Y-band check so a
     * target merely flying or swimming past overhead/below doesn't register as "cornered".
     */
    private boolean withinKickReach(LivingEntity target) {
        double reach = (mob.getBbWidth() + target.getBbWidth()) / 2.0D + REACH_PAD;
        double dx = target.getX() - mob.getX();
        double dz = target.getZ() - mob.getZ();
        if (dx * dx + dz * dz > reach * reach) return false;
        return Math.abs(target.getY() - mob.getY()) <= Math.max(mob.getBbHeight(), target.getBbHeight());
    }
}
