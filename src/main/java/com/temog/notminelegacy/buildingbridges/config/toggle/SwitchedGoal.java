package com.temog.notminelegacy.buildingbridges.config.toggle;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;

/**
 * Generic goal wrapper that makes a Building Bridges goal obey a master switch in both directions at runtime.
 * Active mode runs the delegate only while the gate is on; inverted mode (used to keep a native goal that a bridge
 * removed) runs the delegate only while the gate is off. Mod-agnostic: no AI mod imports.
 */
public final class SwitchedGoal extends Goal {
    private final Goal delegate;
    private final BooleanSupplier gate;
    private final boolean inverted;

    private SwitchedGoal(Goal delegate, BooleanSupplier gate, boolean inverted) {
        this.delegate = delegate;
        this.gate = gate;
        this.inverted = inverted;
        EnumSet<Flag> flags = delegate.getFlags();
        this.setFlags(flags.isEmpty() ? EnumSet.noneOf(Flag.class) : EnumSet.copyOf(flags));
    }

    /** Wrap {@code goal} so it runs only while {@code gate} is on. */
    public static Goal on(BooleanSupplier gate, Goal goal) {
        return new SwitchedGoal(goal, gate, false);
    }

    /** Wrap a native goal so it runs only while {@code gate} is off. */
    public static Goal whenOff(BooleanSupplier gate, Goal goal) {
        return new SwitchedGoal(goal, gate, true);
    }

    /**
     * Removes every goal matching {@code match} from {@code selector} (exactly like {@code removeAllGoals}) but keeps
     * each removed native goal alive at its old priority, active only while {@code gate} is off. Call this where a
     * bridge replaces a native goal, so switching the bridge off gives the native behaviour back.
     */
    public static void replaceNative(GoalSelector selector, Predicate<Goal> match, BooleanSupplier gate) {
        List<WrappedGoal> removed = new ArrayList<>();
        for (WrappedGoal w : selector.getAvailableGoals()) {
            if (match.test(w.getGoal())) removed.add(w);
        }
        selector.removeAllGoals(match);
        for (WrappedGoal w : removed) {
            selector.addGoal(w.getPriority(), whenOff(gate, w.getGoal()));
        }
    }

    /** The wrapped goal, for identity checks such as {@code instanceof}. */
    public Goal delegate() {
        return delegate;
    }

    /** {@code goal} itself, or the goal it wraps when it is a SwitchedGoal. */
    public static Goal unwrap(Goal goal) {
        return goal instanceof SwitchedGoal s ? s.delegate : goal;
    }

    private boolean open() {
        return gate.getAsBoolean() != inverted;
    }

    @Override
    public boolean canUse() {
        return open() && delegate.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return open() && delegate.canContinueToUse();
    }

    @Override
    public boolean isInterruptable() {
        return delegate.isInterruptable();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return delegate.requiresUpdateEveryTick();
    }

    @Override
    public void start() {
        delegate.start();
    }

    @Override
    public void stop() {
        delegate.stop();
    }

    @Override
    public void tick() {
        delegate.tick();
    }
}
