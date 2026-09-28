package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;

/**
 * Bridge interface implemented by {@code CatCockroachHuntMixin} on vanilla {@code Cat} — lets the
 * roach side (threat-avoid goal, priority-0 hunting-cat avoid, {@code isEmergencyContainerShelter}
 * memo) ask "is any nearby cat currently hunting me" without importing anything cat-goal-specific,
 * and lets the cat's own hunt goal drive the session without an AM import (see plan §4.2: "the cat
 * mixin must not import AM classes" — roach identity is checked through
 * {@link CockroachSpiderPredation} instead).
 */
public interface CatCockroachHunter {
    /** True while a live, held-or-chased target is set — {@code
     *  buildingbridges$getHuntedCockroach() != null && it.isAlive()}. */
    boolean buildingbridges$isHuntingCockroach();

    @Nullable
    LivingEntity buildingbridges$getHuntedCockroach();

    void buildingbridges$setHuntedCockroach(@Nullable LivingEntity roach);
}
