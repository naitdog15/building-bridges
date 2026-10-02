package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Opportunistic-with-caution baby hunting for all three Naturalist snake variants, driven by
 * each snake's own {@code fears} list (see {@code ecosystem/{snake,coral_snake,rattlesnake}.json}).
 *
 * <p>Adults of a feared species are dangerous and never targeted; their babies (same
 * {@link EntityType}, {@link LivingEntity#isBaby()}) are opportunistic prey. While closing in,
 * the snake only breaks off into a flee when an adult of that same species has genuinely
 * <em>noticed</em> — either it's already aggroed onto this exact snake ({@code getTarget() ==
 * this snake}, e.g. via an elephant/rhino calf-defense reaction) within {@link #NOTICE_AGGRO_RADIUS},
 * or it's simply standing right on top of the snake ({@link #NOTICE_PROXIMITY_RADIUS_SQ}, a tight
 * self-preservation instinct that applies even to species with no defense-goal wiring at all).
 * A calm, un-aggroed parent standing a few blocks away — the normal state for a baby with its
 * herd — does <em>not</em> trigger a flee; without this distinction the snake would break off
 * after its very first bite and never land a second one, since a baby is essentially always
 * within casual proximity of an adult. Once fleeing, the snake resumes the same hunt after
 * reaching {@link #SAFE_DISTANCE_SQ}. This flee/resume cycle is capped at {@link #MAX_ATTEMPTS}
 * flees or {@link #MAX_DURATION_TICKS} total ticks since the hunt began — whichever comes first —
 * at which point the snake gives up for {@link #GIVE_UP_COOLDOWN_TICKS} and falls through to its
 * other goals (native search-for-items, random stroll, etc.). Only a successful bite that kills
 * the baby ends the session cleanly with no cooldown penalty — a single non-lethal bite is not
 * treated as a finished hunt, so the snake keeps pressing the same target every {@link
 * #BITE_COOLDOWN_TICKS} until it's actually dead or a genuine flee interrupts it.
 *
 * <p>Bites are applied via {@code doHurtTarget} directly (this goal manages its own movement and
 * never touches {@code setTarget()}/the target-selector), so the existing per-variant damage
 * grafts in {@code NaturalistSnakeCockroachPredationMixin} (serious venom, poison immunity, the
 * roadrunner courtesy) apply unchanged. Registered for all three snake variants at goalSelector
 * priority 2 (ties with native {@code SearchForItemsGoal} and, on rattlesnakes, with
 * {@link SnakeWarnThreatGoal} — acceptable per this codebase's established tie tolerance). Bails
 * whenever {@code getTarget() != null} so real combat (hurt-by, angry-at-player, the rattlesnake
 * strike goal) always takes precedence — with one exception: if the entity that just became the
 * snake's target is the very adult it's fleeing from (native {@code HurtByTargetGoal} reacting to
 * a landed hit), this goal reclaims control (clears the target back to {@code null}) instead of
 * yielding, so a hit from the feared adult never turns into a stand-and-fight. That same hit is
 * answered with one reflexive {@code doHurtTarget} bite back — the snake still keeps fleeing
 * immediately afterward, it never stops moving away to trade blows.
 */
public class SnakeYoungHuntGoal extends Goal {

    private static final double SEARCH_RADIUS       = 16.0D;
    /** Radius within which an adult already aggroed onto this snake counts as "noticed". */
    private static final double NOTICE_AGGRO_RADIUS  = 16.0D;
    /** Tight self-preservation radius: an adult this close counts as "noticed" even with no aggro. */
    private static final double NOTICE_PROXIMITY_RADIUS_SQ = 5.0D * 5.0D;
    private static final double SAFE_DISTANCE_SQ     = 14.0D * 14.0D;
    private static final double STRIKE_RANGE_SQ      = 2.5D * 2.5D;
    private static final int    REPATH_INTERVAL_TICKS = 10;
    private static final int    BITE_COOLDOWN_TICKS   = 20;
    private static final double APPROACH_SPEED        = 1.0D;
    private static final double FLEE_SPEED            = 1.2D;
    private static final int    FLEE_HORIZONTAL        = 16;
    private static final int    FLEE_VERTICAL           = 7;

    /** Flee interruptions allowed before giving up (per user spec). */
    private static final int MAX_ATTEMPTS = 5;
    /** Total ticks a single hunt session may run before giving up (per user spec, 30 s). */
    private static final int MAX_DURATION_TICKS = 600;
    /** Cooldown after giving up before this snake will start a new hunt session. */
    private static final int GIVE_UP_COOLDOWN_TICKS = 400;

    private final PathfinderMob snake;

    @Nullable
    private LivingEntity huntTarget;
    @Nullable
    private LivingEntity fleeingFrom;
    private boolean fleeing;

    private int attempts;
    /** -1 = no session in progress. */
    private long sessionStartTick = -1;
    private long giveUpUntilTick = 0;
    private long lastRepathTick = 0;
    private long lastBiteTick = 0;
    /** {@code getLastHurtByMobTimestamp()} value already answered with a retaliation bite. */
    private int lastReactedHurtTimestamp = -1;

    public SnakeYoungHuntGoal(PathfinderMob snake) {
        this.snake = snake;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        this.reclaimTargetFromHurtByGoal();
        if (this.snake.getTarget() != null || this.snake.isSleeping()) {
            return false;
        }

        long now = this.snake.tickCount;
        if (now < this.giveUpUntilTick) {
            return false;
        }

        // Resume an in-progress pursuit (hunting or fleeing) if the target is still valid.
        if (this.huntTarget != null && this.huntTarget.isAlive() && this.huntTarget.isBaby()) {
            return true;
        }

        boolean freshSession = this.sessionStartTick < 0;
        if (!freshSession && this.isSessionExpired(now)) {
            this.giveUp(now);
            return false;
        }

        ResourceLocation snakeId = ForgeRegistries.ENTITY_TYPES.getKey(this.snake.getType());
        EcosystemSpec spec = snakeId == null ? null : EcosystemLoader.get(snakeId);
        if (spec == null || spec.fears.isEmpty()) {
            return false;
        }

        LivingEntity candidate = this.findNearbyBaby(spec);
        if (candidate == null) {
            return false;
        }

        this.huntTarget = candidate;
        this.fleeing = false;
        this.fleeingFrom = null;
        if (freshSession) {
            this.sessionStartTick = now;
            this.attempts = 0;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        this.reclaimTargetFromHurtByGoal();
        if (this.snake.getTarget() != null || this.snake.isSleeping()) {
            return false;
        }
        long now = this.snake.tickCount;
        if (this.isSessionExpired(now)) {
            this.giveUp(now);
            return false;
        }
        return this.huntTarget != null && this.huntTarget.isAlive();
    }

    @Override
    public void stop() {
        this.snake.getNavigation().stop();
        this.fleeing = false;
        this.fleeingFrom = null;
        // Session counters (attempts/sessionStartTick/huntTarget) are intentionally NOT cleared
        // here — a transient stop (e.g. distracted by real combat) should resume the same
        // session next time canUse() runs, still counted against the same time/attempt budget.
    }

    @Override
    public void tick() {
        if (this.huntTarget == null || !this.huntTarget.isAlive()) {
            return;
        }
        long now = this.snake.tickCount;

        if (this.fleeing) {
            this.tickFlee(now);
            return;
        }

        LivingEntity noticingAdult = this.findNoticingAdult(this.huntTarget.getType());
        if (noticingAdult != null) {
            this.attempts++;
            this.fleeing = true;
            this.fleeingFrom = noticingAdult;
            this.snake.getNavigation().stop();
            return;
        }

        if (now - this.lastRepathTick >= REPATH_INTERVAL_TICKS) {
            this.lastRepathTick = now;
            this.snake.getNavigation().moveTo(this.huntTarget, APPROACH_SPEED);
        }
        this.snake.getLookControl().setLookAt(this.huntTarget, 30.0F, 30.0F);

        if (this.snake.distanceToSqr(this.huntTarget) <= STRIKE_RANGE_SQ
                && now - this.lastBiteTick >= BITE_COOLDOWN_TICKS) {
            this.lastBiteTick = now;
            this.snake.doHurtTarget(this.huntTarget);
            if (!this.huntTarget.isAlive()) {
                // Caught its meal — clean reset, no give-up cooldown penalty.
                this.huntTarget = null;
                this.attempts = 0;
                this.sessionStartTick = -1;
            }
        }
    }

    private void tickFlee(long now) {
        if (this.fleeingFrom == null || !this.fleeingFrom.isAlive()
                || this.snake.distanceToSqr(this.fleeingFrom) >= SAFE_DISTANCE_SQ) {
            this.fleeing = false;
            this.fleeingFrom = null;
            return;
        }

        this.tryBiteBackAtFleeingFrom(now);

        if (now - this.lastRepathTick >= REPATH_INTERVAL_TICKS) {
            this.lastRepathTick = now;
            Vec3 away = DefaultRandomPos.getPosAway(this.snake, FLEE_HORIZONTAL, FLEE_VERTICAL,
                    this.fleeingFrom.position());
            if (away != null) {
                this.snake.getNavigation().moveTo(away.x, away.y, away.z, FLEE_SPEED);
            }
        }
    }

    /**
     * If the entity we're fleeing from just landed a hit, native {@code HurtByTargetGoal}
     * (targetSelector priority 1, ticked before this goal's own {@code goalSelector} each server
     * tick) will have already set it as this snake's real combat target this same tick. Left
     * alone, that hands movement to the native melee-attack goal on the very next pass — a
     * stand-and-fight. Reclaiming it back to {@code null} here keeps this goal in control so the
     * snake bites back (see {@link #tryBiteBackAtFleeingFrom}) without ever stopping its flee.
     */
    private void reclaimTargetFromHurtByGoal() {
        if (this.fleeing && this.fleeingFrom != null && this.snake.getTarget() == this.fleeingFrom) {
            this.snake.setTarget(null);
        }
    }

    /**
     * Reflexive retaliation: if {@link #fleeingFrom} just hurt this snake (a new
     * {@code getLastHurtByMobTimestamp()} value we haven't already answered), bite back once via
     * the normal {@code doHurtTarget} path — venom/poison-immunity grafts apply as usual — then
     * keep fleeing. The snake never stops moving away to trade blows.
     */
    private void tryBiteBackAtFleeingFrom(long now) {
        if (this.fleeingFrom == null || now - this.lastBiteTick < BITE_COOLDOWN_TICKS) {
            return;
        }
        LivingEntity attacker = this.snake.getLastHurtByMob();
        int hurtTimestamp = this.snake.getLastHurtByMobTimestamp();
        if (attacker == this.fleeingFrom && hurtTimestamp != this.lastReactedHurtTimestamp) {
            this.lastReactedHurtTimestamp = hurtTimestamp;
            this.lastBiteTick = now;
            this.snake.doHurtTarget(attacker);
        }
    }

    private boolean isSessionExpired(long now) {
        return this.sessionStartTick >= 0
                && (now - this.sessionStartTick >= MAX_DURATION_TICKS || this.attempts >= MAX_ATTEMPTS);
    }

    private void giveUp(long now) {
        this.huntTarget = null;
        this.fleeing = false;
        this.fleeingFrom = null;
        this.attempts = 0;
        this.sessionStartTick = -1;
        this.giveUpUntilTick = now + GIVE_UP_COOLDOWN_TICKS;
    }

    @Nullable
    private LivingEntity findNearbyBaby(EcosystemSpec spec) {
        List<LivingEntity> nearby = this.snake.level().getEntitiesOfClass(LivingEntity.class,
                this.snake.getBoundingBox().inflate(SEARCH_RADIUS),
                entity -> entity.isAlive() && entity.isBaby()
                        && !EcosystemTameGuard.isProtectedPet(entity)
                        && spec.isFear(entity.getType())
                        && !spec.isNeutral(entity.getType()));
        return this.nearest(nearby);
    }

    /**
     * An adult of {@code babyType} counts as having "noticed" this snake if it's either already
     * aggroed onto it specifically (the meaningful signal — e.g. an elephant/rhino calf-defense
     * reaction) or simply too close to ignore regardless of aggro state. Plain proximity to a
     * calm, un-aggroed adult is deliberately NOT enough — see the class javadoc.
     */
    @Nullable
    private LivingEntity findNoticingAdult(EntityType<?> babyType) {
        List<Mob> nearby = this.snake.level().getEntitiesOfClass(Mob.class,
                this.snake.getBoundingBox().inflate(NOTICE_AGGRO_RADIUS),
                entity -> entity.isAlive() && !entity.isBaby() && entity.getType() == babyType
                        && (entity.getTarget() == this.snake
                                || this.snake.distanceToSqr(entity) <= NOTICE_PROXIMITY_RADIUS_SQ));
        return this.nearest(nearby);
    }

    @Nullable
    private <T extends LivingEntity> T nearest(List<T> candidates) {
        T nearest = null;
        double best = Double.MAX_VALUE;
        for (T candidate : candidates) {
            double dist = this.snake.distanceToSqr(candidate);
            if (dist < best) {
                best = dist;
                nearest = candidate;
            }
        }
        return nearest;
    }
}
