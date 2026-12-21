package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;

import java.util.function.Predicate;

/**
 * Feature 2 (threat avoidance) — plan §1 table + §4.2. A vanilla {@link AvoidEntityGoal} (the 7-arg
 * constructor: mob, avoid class, avoid predicate, max distance, walk speed, sprint speed, predicate
 * on the avoid entity) shared by all four table entries — Iron Golem and a hunting Cat at priority
 * 0, any other Cat and a Villager at priority 2 — adding only the two things every entry needs on
 * top of stock {@code AvoidEntityGoal} behaviour:
 * <ul>
 *   <li>{@link #canUse()}'s AABB scan (inside {@code super.canUse()}) is throttled to 1 tick in 4,
 *       staggered per-mob by entity id, so a swarm of roaches isn't running four of these queries
 *       every single tick each.</li>
 *   <li>a roach that is held, burrowing or container-camping never (re)starts an avoid — it has no
 *       navigation of its own worth redirecting.</li>
 * </ul>
 * A priority-2 entry additionally sits out entirely while the level is swarming
 * ({@code swarmGated = true} — construction-time, per the plan's table row), trading a little
 * realism for crowd cost. The priority-0 entries (Iron Golem, a hunting Cat) gate genuine danger and
 * always run regardless of swarm size, so they pass {@code swarmGated = false}.
 *
 * <p>{@code T}'s avoid class is always a vanilla type (Iron Golem, Cat or Villager) — the "not
 * hunting"/"hunting only" distinction between the two Cat entries lives entirely in the
 * {@code avoidPredicate} each caller supplies (via {@link CatCockroachHunter}, never an AM import).
 */
public class CockroachThreatAvoidGoal<T extends LivingEntity> extends AvoidEntityGoal<T> {

    /** {@link #canUse()}'s own scan runs on this cadence — plan §4.2: "the AABB query runs 1 tick
     *  in 4, staggered". A {@code getGameTime()} deadline (the house idiom
     *  {@code CockroachDarknessGuiderGoal#nextRollGameTime} uses), not a {@code mob.tickCount}
     *  modulo: {@code tickCount} is per-instance, never persisted, and resets on every spawn/chunk
     *  reload, so its parity relative to {@code GoalSelector}'s own independent
     *  {@code (server tick + id) % 2} stagger (see {@code Mob#serverAiStep}) is effectively a coin
     *  flip per entity — for roughly half of all roaches, {@code (tickCount + id) % 4} would never
     *  hit 0 on any tick {@code canUse()} is actually reachable on, permanently disabling every
     *  threat goal built from this class for that roach. A deadline compared against the level's
     *  own game time has no such per-instance drift. */
    private static final int CANUSE_THROTTLE_INTERVAL_TICKS = 4;

    /** True for the priority-2 table rows (Cat-not-hunting, Villager): they sit out entirely while
     *  {@link CockroachSwarmPressure#isSwarming(ServerLevel)}, unlike the priority-0 rows. */
    private final boolean swarmGated;

    /** Next game time {@link #canUse()} is even allowed to re-run its AABB scan — seeded on first
     *  use (see {@link #canUse()}) so a whole swarm spawned on the same tick doesn't scan in
     *  lockstep. */
    private long nextScanGameTime = Long.MIN_VALUE;

    public CockroachThreatAvoidGoal(PathfinderMob roach, Class<T> avoidClass, Predicate<LivingEntity> avoidPredicate,
            float maxDist, double walkSpeedModifier, double sprintSpeedModifier, boolean swarmGated) {
        // predicateOnAvoidEntity (7th vanilla arg) is left at "always true": none of our avoid
        // classes are Player, so vanilla's usual EntitySelector.NO_CREATIVE_OR_SPECTATOR guard
        // would be a no-op here anyway — the real gating is entirely in avoidPredicate.
        super(roach, avoidClass, avoidPredicate, maxDist, walkSpeedModifier, sprintSpeedModifier, entity -> true);
        this.swarmGated = swarmGated;
    }

    @Override
    public boolean canUse() {
        if (!CockroachConfig.bridgeEnabled()) {
            return false;
        }
        long now = this.mob.level().getGameTime();
        if (this.nextScanGameTime == Long.MIN_VALUE) {
            // First call ever for this goal instance: stagger the very first eligible tick by
            // entity id (plan's own "staggered" requirement) instead of letting every roach built
            // on the same tick roll on the same first tick.
            this.nextScanGameTime = now + this.mob.getId() % CANUSE_THROTTLE_INTERVAL_TICKS;
        }
        if (now < this.nextScanGameTime) {
            return false;
        }
        this.nextScanGameTime = now + CANUSE_THROTTLE_INTERVAL_TICKS;

        if (((CockroachHeldState) this.mob).buildingbridges$isHeldBySpider()
                || ((CockroachBurrowState) this.mob).buildingbridges$isBurrowing()) {
            return false;
        }
        if (this.swarmGated && this.mob.level() instanceof ServerLevel serverLevel
                && CockroachSwarmPressure.isSwarming(serverLevel)) {
            return false;
        }
        return super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return CockroachConfig.bridgeEnabled() && super.canContinueToUse();
    }
}
