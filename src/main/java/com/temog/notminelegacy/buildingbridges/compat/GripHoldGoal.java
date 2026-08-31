package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Holds a gripping mob motionless — and stops it turning to face anything else — for as long as it
 * has ANY passenger, i.e. for the whole duration of a jaw-grip. Added once at {@code registerGoals}
 * time at the highest precedence (priority 0), so per vanilla's own {@code GoalSelector}
 * (\ {@code WrappedGoal.canBeReplacedBy}: a goal is force-stopped the instant a strictly-higher-
 * precedence, interruptible goal's {@code canUse()} goes true), this preempts every other
 * {@code MOVE}/{@code LOOK}/{@code JUMP} goal the instant a grab lands, not just the ones that
 * happen to already be idle.
 *
 * <p>Alex's Mobs' own {@code EntityCrocodile} achieves this same invariant natively, by hand-
 * checking {@code isVehicle()} in each of its own goal classes ({@code CrocodileAIMelee},
 * {@code CrocodileAIRandomSwimming}). Naturalist's Alligator has no such checks anywhere in its
 * native goal set, so rather than patching each of its goal classes individually (fragile — misses
 * any goal added later, and this project already tried gating just the melee/chase goal alone:
 * that only freed the {@code MOVE} flag for whichever *other* ungated movement goal — random
 * swim/stroll, follow-parent, basking — picked it up instead, so the alligator kept wandering/
 * turning while dragging its victim regardless), this claims the flags directly instead.
 *
 * <p>Not used for Crocodile: its native goals already gate correctly, and it deliberately keeps
 * moving toward water while gripping (feeds the death-roll mechanic) — a blanket hold-still would
 * break that intentional behaviour.
 *
 * <p>Claiming the flags only stops other goals from issuing NEW movement commands — it does
 * nothing about a path/move-to order already in flight from whatever goal was running the instant
 * before the grab landed (near-certain, since the grab itself fires from mid-chase). Both
 * {@code PathNavigation.tick()} and {@code MoveControl.tick()} run unconditionally every tick from
 * {@code Mob.tick()}, entirely independent of which goal currently owns the flags, so a stale path
 * keeps executing — the gator visibly keeps sliding for a beat after the grab — until it either
 * completes or times out on its own. That drift is exactly what made hits land inconsistently
 * right after a fresh grab ("tick checking isn't keeping up with the entity's position"). Fixed by
 * explicitly stopping navigation both on {@link #start()} and every {@link #tick()} (defensive —
 * covers a path re-issued mid-grip by anything that isn't gated on {@code isVehicle()}, e.g. a
 * target-selector swap), rather than relying on the stale path to fizzle out by itself.
 */
public class GripHoldGoal extends Goal {

    private final Mob mob;

    public GripHoldGoal(Mob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return mob.isVehicle();
    }

    @Override
    public boolean canContinueToUse() {
        return mob.isVehicle();
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        mob.getNavigation().stop();
    }
}
