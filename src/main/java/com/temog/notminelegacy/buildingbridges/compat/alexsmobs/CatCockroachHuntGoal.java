package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Feature 3 (cat hunt with catch-and-play) — plan §1 + the cat-play addendum, folded into the plan.
 * Registered at priority 10 by {@code CatCockroachHuntMixin}'s {@code registerGoals} TAIL inject,
 * only when Alex's Mobs' cockroach class actually resolves. Reuses the spider-hold plumbing
 * ({@link CockroachHeldState}) exactly like {@code SpiderCockroachPredationMixin} does — minus the
 * poison, per the addendum — rather than inventing a parallel "held by a cat" mechanism, and never
 * imports an Alex's Mobs class itself: every roach check goes through {@link CockroachSpiderPredation}
 * (identity), {@link CockroachHeldState}, {@link CockroachBurrowState} and
 * {@link CockroachMovementState} (all bridge interfaces the roach-side mixins already implement).
 *
 * <p>State machine (plan §1 Feature 3): {@code STALK} (crouch-approach) → {@code POUNCE}
 * (sprint + leap) → catch → {@code HOLD} (puppeted in the cat's mouth, no poison, periodic escape
 * roll) → a release (escape or on-purpose) → {@code WATCH} (still, watching the fleeing roach) →
 * back to {@code STALK} — or gives up for good once {@link CockroachConfig#CAT_HUNT_MAX_CATCHES} is
 * reached, or on any of the timeouts/vetoes in {@link #canContinueToUse()}.
 */
public class CatCockroachHuntGoal extends Goal {

    /** STALK re-paths this often (plan §1). */
    private static final int STALK_REPATH_INTERVAL_TICKS = 10;
    /** STALK → POUNCE once the roach is within this plain distance (plan §1: "dist ≤ 3.0"). */
    private static final double POUNCE_TRIGGER_DISTANCE_SQR = 3.0D * 3.0D;
    /** The leap fires once per POUNCE, inside this plain distance (plan §1: "dist ≤ 1.6"). */
    private static final double LEAP_TRIGGER_DISTANCE_SQR = 1.6D * 1.6D;
    /** Horizontal leap kick added to the cat's own deltaMovement toward the roach. */
    private static final double LEAP_HORIZONTAL_SPEED = 0.4D;
    /** The leap's vertical deltaMovement is SET (not added) to this. */
    private static final double LEAP_VERTICAL_SPEED = 0.3D;
    /** Catch distance (plan §1: "distanceToSqr ≤ 0.8" — already a squared value). */
    private static final double CATCH_DISTANCE_SQR = 0.8D;
    /** POUNCE gives up and returns to STALK if no catch lands within this many ticks. */
    private static final int POUNCE_TIMEOUT_TICKS = 60;
    /** HOLD rolls the escape chance this often. */
    private static final int HOLD_ESCAPE_ROLL_INTERVAL_TICKS = 20;
    /** HOLD's mouth offset ahead of the cat, matching {@code SpiderCockroachPredationMixin}'s own
     *  {@code buildingbridges$getMouthPosition} style (a plain, non-normalized look scale). */
    private static final double MOUTH_LOOK_SCALE = 0.5D;
    /** HOLD puppets the roach at this fraction of the cat's bounding-box height. */
    private static final double MOUTH_HEIGHT_FRACTION = 0.35D;
    /** HOLD's per-tick wriggle: {@code cat.yRot ± WRIGGLE_YAW_DEGREES}. */
    private static final float WRIGGLE_YAW_DEGREES = 25.0F;
    /** An escape release tosses the roach away from the cat at this horizontal speed. */
    private static final double ESCAPE_TOSS_HORIZONTAL_SPEED = 0.3D;
    private static final double ESCAPE_TOSS_VERTICAL_SPEED = 0.2D;
    /** An on-purpose release drops the roach ahead of the cat's look direction (plan §1: "drop 0.6
     *  ahead"), with a much smaller toss than an escape. */
    private static final double PURPOSEFUL_RELEASE_AHEAD_SCALE = 0.6D;
    private static final double PURPOSEFUL_RELEASE_TOSS_VERTICAL_SPEED = 0.1D;
    /** Give-up distance/line-of-sight thresholds (plan §1 "Give up"). */
    private static final double GIVE_UP_DISTANCE_SQR = 16.0D * 16.0D;
    private static final int GIVE_UP_NO_LINE_OF_SIGHT_TICKS = 60;

    private enum HuntPhase {
        STALK,
        POUNCE,
        HOLD,
        WATCH
    }

    private final Cat cat;
    /** {@code () -> temptGoal != null && temptGoal.isRunning()} — supplied by the mixin so this
     *  class never needs a {@code @Shadow} of its own. */
    private final BooleanSupplier temptRunning;

    @Nullable
    private LivingEntity roach;
    private HuntPhase phase = HuntPhase.STALK;
    private int sessionTicks;
    private int phaseTicks;
    private int repathCooldown;
    private int noLineOfSightTicks;
    private int catches;
    private int holdDurationTicks;
    private int watchDurationTicks;
    private boolean pounceLeaped;
    private boolean giveUp;
    /** Stamped in {@link #stop()}; gates the next {@link #canUse()} roll. */
    private long nextSessionGameTime;

    public CatCockroachHuntGoal(Cat cat, BooleanSupplier temptRunning) {
        this.cat = cat;
        this.temptRunning = temptRunning;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (this.cat.level().isClientSide || !CockroachConfig.CAT_HUNT_ENABLED.get()) {
            return false;
        }
        if (this.cat.isBaby()) {
            return false;
        }
        if (this.cat.isTame() && !CockroachConfig.CAT_HUNT_TAMED_CATS.get()) {
            return false;
        }
        if (this.cat.isOrderedToSit() || this.cat.isInSittingPose() || this.cat.isLying() || this.cat.isRelaxStateOne()) {
            return false;
        }
        if (this.temptRunning.getAsBoolean() || this.cat.getTarget() != null || this.cat.isInLove() || this.cat.isInWater()) {
            return false;
        }
        if (!this.cat.getNavigation().isDone()) {
            return false;
        }
        if (this.cat.level().getGameTime() < this.nextSessionGameTime) {
            return false;
        }
        if (this.cat.getRandom().nextInt(CockroachConfig.CAT_HUNT_ROLL_INTERVAL.get()) != 0) {
            return false;
        }

        LivingEntity found = this.findNearestHuntableRoach();
        if (found == null) {
            return false;
        }
        this.roach = found;
        return true;
    }

    @Nullable
    private LivingEntity findNearestHuntableRoach() {
        double radius = CockroachConfig.CAT_HUNT_SEARCH_RADIUS.get();
        AABB searchBox = this.cat.getBoundingBox().inflate(radius, 4.0D, radius);
        List<LivingEntity> candidates = this.cat.level().getEntitiesOfClass(LivingEntity.class, searchBox, this::isHuntable);

        LivingEntity nearest = null;
        double nearestDistanceSqr = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double distanceSqr = this.cat.distanceToSqr(candidate);
            if (distanceSqr < nearestDistanceSqr) {
                nearestDistanceSqr = distanceSqr;
                nearest = candidate;
            }
        }
        return nearest;
    }

    private boolean isHuntable(LivingEntity entity) {
        if (!entity.isAlive() || !CockroachSpiderPredation.isCockroach(entity)) {
            return false;
        }
        if (((CockroachHeldState) entity).buildingbridges$isHeldBySpider()
                || ((CockroachBurrowState) entity).buildingbridges$isBurrowing()) {
            return false;
        }
        if (((CockroachMovementState) entity).buildingbridges$getMoveMode() != CockroachMoveMode.WALK) {
            return false;
        }
        return !entity.isInWater() && this.cat.hasLineOfSight(entity);
    }

    @Override
    public void start() {
        ((CatCockroachHunter) this.cat).buildingbridges$setHuntedCockroach(this.roach);
        this.phase = HuntPhase.STALK;
        this.sessionTicks = 0;
        this.phaseTicks = 0;
        this.repathCooldown = 0;
        this.noLineOfSightTicks = 0;
        this.catches = 0;
        this.pounceLeaped = false;
        this.giveUp = false;
    }

    /**
     * {@code HOLD} pins the roach's position/velocity every tick it runs (plan §1: "Every tick: cat
     * nav stop; roach nav stop") — the same every-tick-pinning shape
     * {@code AMRhinocerosSleepGoal#requiresUpdateEveryTick()} documents needing this override for.
     * Without it, {@code Mob#serverAiStep}'s own {@code (server tick + id) % 2} stagger only calls
     * {@link #tick()} on every OTHER game tick (see {@code GoalSelector#tickRunningGoals}), so the
     * held roach gets one free tick between pins to fall under gravity and let its own
     * {@code PanicGoal} (armed by {@link #catchRoach}'s {@code hurt} call) re-path it — a visible
     * bob/slide instead of a steady hold — and every tick-counted field in this class (session,
     * hold/watch duration, pounce timeout, escape-roll interval, no-line-of-sight) ends up ticking
     * at half rate, doubling all of the plan's own tick counts in practice.
     */
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        if (this.giveUp || this.sessionTicks > CockroachConfig.CAT_HUNT_MAX_SESSION_TICKS.get()) {
            return false;
        }
        LivingEntity r = this.roach;
        if (r == null || !r.isAlive()) {
            return false;
        }
        if (((CockroachBurrowState) r).buildingbridges$isBurrowing()) {
            return false;
        }
        // Outside HOLD, "held" means held by something else (a different cat's session, in the
        // brief window before either grabs it) — during HOLD it is held by THIS cat, which is fine.
        if (this.phase != HuntPhase.HOLD && ((CockroachHeldState) r).buildingbridges$isHeldBySpider()) {
            return false;
        }
        if (((CockroachMovementState) r).buildingbridges$getMoveMode() != CockroachMoveMode.WALK) {
            return false;
        }
        if (this.cat.distanceToSqr(r) > GIVE_UP_DISTANCE_SQR) {
            return false;
        }
        if (this.noLineOfSightTicks > GIVE_UP_NO_LINE_OF_SIGHT_TICKS) {
            return false;
        }
        if (this.cat.hurtTime > 0 || this.cat.getTarget() != null || this.cat.isOrderedToSit()) {
            return false;
        }
        return !this.temptRunning.getAsBoolean() && !this.cat.isInWater();
    }

    @Override
    public void stop() {
        if (this.phase == HuntPhase.HOLD && this.roach != null) {
            this.releaseOnPurpose(this.roach);
        }
        ((CatCockroachHunter) this.cat).buildingbridges$setHuntedCockroach(null);
        this.nextSessionGameTime = this.cat.level().getGameTime() + CockroachConfig.CAT_HUNT_COOLDOWN_TICKS.get();
        this.cat.getNavigation().stop();
        this.roach = null;
    }

    @Override
    public void tick() {
        this.sessionTicks++;
        LivingEntity r = this.roach;
        if (r == null) {
            return;
        }
        if (this.cat.hasLineOfSight(r)) {
            this.noLineOfSightTicks = 0;
        } else {
            this.noLineOfSightTicks++;
        }

        switch (this.phase) {
            case STALK -> this.tickStalk(r);
            case POUNCE -> this.tickPounce(r);
            case HOLD -> this.tickHold(r);
            case WATCH -> this.tickWatch(r);
        }
    }

    private void tickStalk(LivingEntity r) {
        if (this.repathCooldown <= 0) {
            this.cat.getNavigation().moveTo(r, Cat.TEMPT_SPEED_MOD);
            this.repathCooldown = STALK_REPATH_INTERVAL_TICKS;
        } else {
            this.repathCooldown--;
        }
        this.cat.getLookControl().setLookAt(r);
        if (this.cat.distanceToSqr(r) <= POUNCE_TRIGGER_DISTANCE_SQR && this.cat.hasLineOfSight(r)) {
            this.phase = HuntPhase.POUNCE;
            this.phaseTicks = 0;
            this.pounceLeaped = false;
        }
    }

    private void tickPounce(LivingEntity r) {
        this.phaseTicks++;
        this.cat.getNavigation().moveTo(r, Cat.SPRINT_SPEED_MOD);
        this.cat.getLookControl().setLookAt(r);

        double distanceSqr = this.cat.distanceToSqr(r);
        if (!this.pounceLeaped && distanceSqr <= LEAP_TRIGGER_DISTANCE_SQR && this.cat.onGround()) {
            Vec3 towardRoach = r.position().subtract(this.cat.position()).multiply(1.0D, 0.0D, 1.0D);
            if (towardRoach.lengthSqr() >= 1.0E-4D) {
                Vec3 leap = towardRoach.normalize().scale(LEAP_HORIZONTAL_SPEED);
                Vec3 current = this.cat.getDeltaMovement();
                this.cat.setDeltaMovement(current.x + leap.x, LEAP_VERTICAL_SPEED, current.z + leap.z);
            }
            this.pounceLeaped = true;
        }

        if (distanceSqr <= CATCH_DISTANCE_SQR) {
            this.catchRoach(r);
            return;
        }
        if (this.phaseTicks > POUNCE_TIMEOUT_TICKS) {
            this.phase = HuntPhase.STALK;
            this.phaseTicks = 0;
            this.repathCooldown = 0;
        }
    }

    private void catchRoach(LivingEntity r) {
        if (((CockroachHeldState) r).buildingbridges$isHeldBySpider()) {
            // Something else — a spider's own predation mixin runs unconditionally every real tick,
            // independent of this goal's own tick cadence, so entity-update ordering within a
            // single tick can let it grab this same roach first — already holds it. POUNCE has no
            // catch left to make; go back to watching for a free roach rather than stealing this
            // one (plan §1 Feature 3: "a spider never steals a held roach" — this is that
            // guarantee's mirror, so the cat can't steal one either).
            this.phase = HuntPhase.STALK;
            this.phaseTicks = 0;
            this.repathCooldown = 0;
            return;
        }
        this.catches++;
        r.hurt(this.cat.damageSources().mobAttack(this.cat), CockroachConfig.CAT_CATCH_DAMAGE.get().floatValue());
        if (!r.isAlive()) {
            // Session ends next tick via canContinueToUse()'s isAlive() check; nothing left to hold.
            return;
        }
        ((CockroachMovementState) r).buildingbridges$forceWalk();
        ((CockroachHeldState) r).buildingbridges$setHeldBySpider(this.cat);
        this.cat.playSound(SoundEvents.CAT_PURREOW, 1.0F, 1.0F);
        this.phase = HuntPhase.HOLD;
        this.phaseTicks = 0;
        this.holdDurationTicks = Mth.nextInt(this.cat.getRandom(),
                CockroachConfig.CAT_PLAY_HOLD_MIN_TICKS.get(), CockroachConfig.CAT_PLAY_HOLD_MAX_TICKS.get());
    }

    private void tickHold(LivingEntity r) {
        this.phaseTicks++;
        this.cat.getNavigation().stop();
        if (r instanceof Mob roachMob) {
            roachMob.getNavigation().stop();
        }

        Vec3 mouth = this.mouthPosition();
        r.setPos(mouth.x, mouth.y, mouth.z);
        r.setDeltaMovement(Vec3.ZERO);
        r.setYRot(this.cat.getYRot() + (this.cat.getRandom().nextFloat() - 0.5F) * 2.0F * WRIGGLE_YAW_DEGREES);

        if (this.phaseTicks % HOLD_ESCAPE_ROLL_INTERVAL_TICKS == 0
                && this.cat.getRandom().nextDouble() < CockroachConfig.CAT_HUNT_ESCAPE_CHANCE.get()) {
            this.releaseAsEscape(r);
            this.enterWatchOrGiveUp();
            return;
        }
        if (this.phaseTicks >= this.holdDurationTicks) {
            this.releaseOnPurpose(r);
            this.enterWatchOrGiveUp();
        }
    }

    private Vec3 mouthPosition() {
        Vec3 look = this.cat.getLookAngle().multiply(MOUTH_LOOK_SCALE, 0.0D, MOUTH_LOOK_SCALE);
        return new Vec3(this.cat.getX() + look.x, this.cat.getY() + this.cat.getBbHeight() * MOUTH_HEIGHT_FRACTION,
                this.cat.getZ() + look.z);
    }

    /** HOLD's periodic escape roll succeeded — the roach wriggles free and bolts away from the cat. */
    private void releaseAsEscape(LivingEntity r) {
        Vec3 away = r.position().subtract(this.cat.position()).multiply(1.0D, 0.0D, 1.0D);
        if (away.lengthSqr() < 1.0E-4D) {
            away = this.cat.getLookAngle().multiply(-1.0D, 0.0D, -1.0D);
        }
        away = away.normalize().scale(ESCAPE_TOSS_HORIZONTAL_SPEED);
        this.releaseHeldRoach(r, away.x, ESCAPE_TOSS_VERTICAL_SPEED, away.z);
    }

    /** The cat lets go on purpose — HOLD's own timeout, or {@link #stop()} ending the session while
     *  still holding (preemption, a give-up, the roach going out of range, etc). */
    private void releaseOnPurpose(LivingEntity r) {
        Vec3 ahead = this.cat.getLookAngle().multiply(PURPOSEFUL_RELEASE_AHEAD_SCALE, 0.0D, PURPOSEFUL_RELEASE_AHEAD_SCALE);
        this.releaseHeldRoach(r, ahead.x, PURPOSEFUL_RELEASE_TOSS_VERTICAL_SPEED, ahead.z);
    }

    private void releaseHeldRoach(LivingEntity r, double vx, double vy, double vz) {
        ((CockroachHeldState) r).buildingbridges$setHeldBySpider(null);
        r.setDeltaMovement(vx, vy, vz);
        r.hurtMarked = true;
    }

    /** After either HOLD release: always leaves HOLD (so {@link #stop()} never re-releases the
     *  roach it just let go of) and, past the catch cap, sets {@link #giveUp} so the very next
     *  {@link #canContinueToUse()} ends the session on the spot — "gives up after the release"
     *  (plan §1) rather than settling into a WATCH that never gets a chance to tick. */
    private void enterWatchOrGiveUp() {
        this.phase = HuntPhase.WATCH;
        this.phaseTicks = 0;
        if (this.catches >= CockroachConfig.CAT_HUNT_MAX_CATCHES.get()) {
            this.giveUp = true;
            return;
        }
        this.watchDurationTicks = Mth.nextInt(this.cat.getRandom(),
                CockroachConfig.CAT_PLAY_RELEASE_MIN_TICKS.get(), CockroachConfig.CAT_PLAY_RELEASE_MAX_TICKS.get());
    }

    private void tickWatch(LivingEntity r) {
        this.phaseTicks++;
        this.cat.getLookControl().setLookAt(r);
        if (this.phaseTicks >= this.watchDurationTicks) {
            this.phase = HuntPhase.STALK;
            this.phaseTicks = 0;
            this.repathCooldown = 0;
        }
    }
}
