package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.world.entity.LivingEntity;

/**
 * Combat state bridged between {@code NaturalistAlligatorCombatMixin} (owns the synced accessor)
 * and the generic-dispatch attack/immobility mixins ({@code AlligatorGrabAttackMixin},
 * {@code AlligatorLivingEntityMixin}) that can't soft-target {@code Alligator} directly because
 * the methods they inject into ({@code doHurtTarget}, {@code isImmobile}, {@code hurt}) are
 * declared on {@code Mob}/{@code LivingEntity}, not on {@code Alligator} itself.
 */
public interface IAlligatorCombat {
    int buildingbridges$getStunTicks();
    void buildingbridges$setStunTicks(int ticks);

    /**
     * Cancels an in-progress post-grip flee (see {@code CrocodilianFleeGoal}) — a no-op if flee
     * isn't currently active. Called from {@code AlligatorLivingEntityMixin}'s {@code hurt()} hook
     * when the fled-from target lands a hit, so the alligator "forgets the flight and reroutes to
     * attack" instead of finishing out the flee timer.
     */
    void buildingbridges$cancelFlee();

    /** The entity currently being fled from, or null if no flee is active. Used by the same hurt() check above. */
    LivingEntity buildingbridges$getFleeTarget();

    /**
     * Arms the post-grip flee (see {@code CrocodilianFleeGoal}) with the given fled-from target
     * and duration. Used by both the health-based ejection ({@code NaturalistAlligatorCombatMixin})
     * and the terrain-safety ejection ({@code AlligatorGrabRiderMixin}) so a forced release always
     * gives the alligator a moment to move away before its attack goal — freed the instant
     * {@code isVehicle()} goes false — can immediately re-engage the same target from the same
     * unsafe spot (e.g. re-grabbing into the same wall the very next tick). No-op if the flee goal
     * hasn't been constructed yet (client-side; see the null-safety note on the other flee methods).
     */
    void buildingbridges$activateFlee(LivingEntity fleeFrom, int durationTicks);
}
