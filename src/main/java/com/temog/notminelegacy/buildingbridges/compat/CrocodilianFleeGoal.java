package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Generic "flee after losing grip" goal, shared by Alligator and Crocodile's health-triggered
 * grip ejection ({@link GripEjectionSupport}). Added once at {@code registerGoals} time like any
 * other goal, but stays dormant ({@code canUse()} false) until externally armed via
 * {@link #activate}, mirroring {@code AlligatorBaskGoal}'s "persistent, externally-triggered"
 * shape rather than being freshly constructed per event.
 *
 * <p>Registered at a high-precedence (low-number) goalSelector priority by each species' own
 * mixin so it preempts the attack goal for its duration. Once {@code ticksRemaining} reaches
 * zero — either by natural expiry or {@link #cancel()} — {@code canUse()}/{@code canContinueToUse()}
 * both go false and this steps out of the way — "return to attacking" needs no explicit resume
 * logic, the mob's existing target/attack goals simply become eligible for the MOVE flag again on
 * their own (the target field is never cleared during a flee, so the same attack goal just resumes
 * against the same target).
 *
 * <p>Tracks the fled-from entity itself (not just a snapshot position), for two reasons: repathing
 * away from its *current* position each time the current flee path completes reads better than
 * fleeing a stale point, and it lets each species' own hurt() hook check "did the flee target
 * specifically land this hit" via {@link #getFleeFrom()} to cut the flee short on interruption.
 *
 * <p>Species-agnostic: only touches {@link PathfinderMob}-level API, so one class serves both.
 */
public class CrocodilianFleeGoal extends Goal {

    private static final int FLEE_SEARCH_HORIZONTAL = 16;
    private static final int FLEE_SEARCH_VERTICAL = 7;
    private static final double FLEE_SPEED = 1.3D;

    private final PathfinderMob mob;
    private LivingEntity fleeFrom;
    private int ticksRemaining;

    public CrocodilianFleeGoal(PathfinderMob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    /** Arms the goal to become eligible on the next goal-selection pass. */
    public void activate(LivingEntity fleeFrom, int durationTicks) {
        this.fleeFrom = fleeFrom;
        this.ticksRemaining = durationTicks;
    }

    /** The entity currently being fled from, or null if not active. */
    public LivingEntity getFleeFrom() {
        return fleeFrom;
    }

    public boolean isActive() {
        return ticksRemaining > 0;
    }

    /** Ends the flee immediately — e.g. the fled-from target landed a hit and it's fighting back instead. */
    public void cancel() {
        ticksRemaining = 0;
    }

    @Override
    public boolean canUse() {
        return ticksRemaining > 0;
    }

    @Override
    public boolean canContinueToUse() {
        return ticksRemaining > 0;
    }

    @Override
    public void start() {
        moveAway();
    }

    @Override
    public void tick() {
        ticksRemaining--;
        if (mob.getNavigation().isDone()) {
            moveAway();
        }
    }

    @Override
    public void stop() {
        ticksRemaining = 0;
    }

    private void moveAway() {
        if (fleeFrom == null || !fleeFrom.isAlive()) return;
        Vec3 away = DefaultRandomPos.getPosAway(mob, FLEE_SEARCH_HORIZONTAL, FLEE_SEARCH_VERTICAL, fleeFrom.position());
        if (away != null) {
            mob.getNavigation().moveTo(away.x, away.y, away.z, FLEE_SPEED);
        }
    }
}
