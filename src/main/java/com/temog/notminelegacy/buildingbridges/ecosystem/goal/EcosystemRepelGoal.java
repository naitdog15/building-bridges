package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

/**
 * Species-agnostic consumer of the {@code repels} ecosystem relationship: {@code self} actively
 * drives away any listed species that has turned to attack it — no damage, no pursuit, just a
 * target-clear and a shove in the opposite direction (skunk spray).
 *
 * <p>Recon digest ("repel-scavtargets"): skunk has zero native machinery for this — its own
 * {@code SprayGoal}/harassed-time auto-trigger apply status effects and paint a spray block, but
 * never touch the sprayer's own {@code getTarget()} or navigation. This class is the from-scratch
 * build that digest called for. (Tasmanian Devil, the other {@code repels} consumer, does NOT use
 * this class — its native {@code scareMobsTime} side effect already does the identical
 * clear+nudge over {@code Monster.class} for free; see {@code AMTasmanianDevilHowlGoal}, which
 * only ever triggers that native path and would just fight it if it also ran this goal.)
 *
 * <p>Lives in the mod-import-free {@code ecosystem.goal} package like {@link
 * EcosystemDefensiveKickGoal}/{@link EcosystemScavengeItemsGoal} — the only species-specific
 * wrinkle (the flavour cue that sells the displacement: skunk's spray timer, a roar, whatever)
 * is threaded through the constructor {@link Consumer} instead of being hardcoded here.
 *
 * <p>{@link Goal.Flag#LOOK} only — {@code self} never moves for this goal; every bit of the
 * displacement (target-clear, path-away) acts on the OTHER mob, whose own goal selector picks up
 * the dropped target on its own very next evaluation once {@code getTarget()} goes null. There is
 * deliberately no {@code MOVE} claim here to compete with self's other goals over.
 *
 * <p><b>One-shot shape</b> (same pattern as {@link EcosystemDefensiveKickGoal}): {@link #canUse()}
 * does the full AABB scan and stashes whichever harassers it finds; {@link #canContinueToUse()}
 * always returns {@code false} so the goal never holds a running slot for nothing; {@link
 * #start()} re-validates liveness and performs the actual clear+nudge. The whole effect is
 * instantaneous, so there is nothing useful left to do on a second tick — the ~200-tick {@link
 * #cooldownUntil} gate (set only once an actual displacement lands) is what stands between one
 * activation and the next, exactly mirroring the native devil's own harassed-time cooldown shape
 * without copying its fields.
 *
 * <p>Scan target is {@link PathfinderMob}, not the constructor's bare {@link Mob} self-type,
 * because {@link LandRandomPos#getPosAway} requires it (matches every other flee-nudge call site
 * in this repo, e.g. {@code CrocodilianFleeGoal}, {@code NaturalistBearCubReactionGoal}) — every
 * real-world {@code repels} entry (wolf/fox/grizzly_bear/naturalist:bear) is a
 * {@code PathfinderMob} subtype in practice, so this is not a real restriction.
 */
public class EcosystemRepelGoal extends Goal {

    /** Cooldown after a landed displacement, so the same harasser isn't re-cleared every tick. */
    private static final int COOLDOWN_TICKS = 200;

    private final Mob self;
    private final double scanRadius;

    /** Fired once per activation (not once per harasser) — null for species with no flavour cue. */
    @Nullable
    private final Consumer<Mob> repelCue;

    /** Resolved once at construction; re-used every {@link #spec()} call as the loader key. */
    @Nullable
    private final ResourceLocation selfTypeId;

    /** self.tickCount gate set after each landed displacement. */
    private int cooldownUntil = 0;

    /** Harassers found by {@link #canUse()}, consumed and cleared by {@link #start()} the same tick. */
    private List<PathfinderMob> pendingHarassers = Collections.emptyList();

    public EcosystemRepelGoal(Mob self, double scanRadius, @Nullable Consumer<Mob> repelCue) {
        this.self = self;
        this.scanRadius = scanRadius;
        this.repelCue = repelCue;
        this.selfTypeId = ForgeRegistries.ENTITY_TYPES.getKey(self.getType());
        this.setFlags(EnumSet.of(Flag.LOOK));
    }

    /**
     * Re-fetched every call rather than cached on the instance — the ecosystem loader re-parses
     * all specs on every datapack reload, and a cached reference would silently keep serving a
     * stale (or since-deleted) {@link EcosystemSpec}.
     */
    @Nullable
    private EcosystemSpec spec() {
        return selfTypeId != null ? EcosystemLoader.get(selfTypeId) : null;
    }

    @Override
    public boolean canUse() {
        if (self.level().isClientSide()) return false;
        if (self.tickCount < cooldownUntil) return false;
        if (self.isBaby()) return false; // juveniles do not repel

        EcosystemSpec spec = spec();
        if (spec == null || spec.repels.isEmpty()) return false;

        // Only mobs actually harassing self (getTarget() == self) are ever acted on — a
        // repels-listed species merely wandering nearby without having turned on self is left
        // alone, matching "drives away" (a reactive deterrent) rather than "sight-aggros".
        pendingHarassers = self.level().getEntitiesOfClass(PathfinderMob.class,
                self.getBoundingBox().inflate(scanRadius),
                m -> m != self && m.isAlive() && spec.isRepelTarget(m.getType()) && m.getTarget() == self);
        return !pendingHarassers.isEmpty();
    }

    @Override
    public boolean canContinueToUse() {
        // One-shot — see class javadoc. Returning false immediately lets canUse() re-arm on the
        // very next tick against a fresh harasser set (cooldown permitting) instead of holding
        // the running-goal slot for a goal with nothing left to do.
        return false;
    }

    @Override
    public void start() {
        List<PathfinderMob> harassers = pendingHarassers;
        pendingHarassers = Collections.emptyList();

        boolean displacedAny = false;
        for (PathfinderMob harasser : harassers) {
            if (!harasser.isAlive()) continue; // may have died between canUse() and start()
            displace(harasser, self.position());
            displacedAny = true;
        }
        if (!displacedAny) return;

        if (repelCue != null) repelCue.accept(self);
        cooldownUntil = self.tickCount + COOLDOWN_TICKS;
    }

    /**
     * Clears {@code target}'s AI target/revenge-target and orders it away from {@code from} — the
     * same target-clear + {@link LandRandomPos} flee-nudge AM's own {@code EntityTasmanianDevil}
     * already applies natively via {@code scareMobsTime} (mirrored here rather than reused
     * directly since that native loop is a private instance field with no public entry point).
     * Package-private and static so {@link EcosystemScavengeDisplaceGoal} shares the exact same
     * mechanics instead of a second hand-rolled copy.
     */
    static void displace(PathfinderMob target, Vec3 from) {
        target.setTarget(null);
        target.setLastHurtByMob(null);
        Vec3 away = LandRandomPos.getPosAway(target, 20, 7, from);
        if (away != null) {
            target.getNavigation().moveTo(away.x, away.y, away.z, 1.3D);
        }
    }
}
