package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCatfish;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;

/**
 * AM EntityCatfish's melee half of the graft from Naturalist's own {@code Catfish} —
 * see {@code com.starfish_studios.naturalist.common.entity.Catfish#registerGoals}, whose
 * anonymous {@code MeleeAttackGoal} subclass this mirrors exactly: gated on a post-kill
 * cooldown, reset to {@link #KILL_COOLDOWN_TICKS} on every {@code stop()} regardless of
 * whether the goal actually landed a kill (Naturalist's own behaviour — the target simply
 * wandering out of reach also re-arms the cooldown).
 *
 * The target itself is picked by a separate {@code NearestAttackableTargetGoal} registered
 * alongside this goal in {@code AMCatfishBridgeMixin}, filtered against the live catfish's
 * own size-keyed {@code water_prey} ecosystem profile.
 */
public class AMCatfishHuntMeleeGoal extends MeleeAttackGoal {

    public static final int KILL_COOLDOWN_TICKS = 2400; // 2 minutes, matches Naturalist's Catfish

    private final ICatfishHuntBridge bridge;

    public AMCatfishHuntMeleeGoal(EntityCatfish catfish, double speedModifier) {
        super(catfish, speedModifier, false);
        this.bridge = (ICatfishHuntBridge) catfish;
    }

    @Override
    public boolean canUse() {
        return super.canUse() && !bridge.buildingbridges$hasHuntCooldown();
    }

    @Override
    public void stop() {
        super.stop();
        bridge.buildingbridges$setHuntCooldown(KILL_COOLDOWN_TICKS);
    }
}
