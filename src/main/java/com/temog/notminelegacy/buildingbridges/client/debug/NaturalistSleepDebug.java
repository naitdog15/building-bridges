package com.temog.notminelegacy.buildingbridges.client.debug;

import com.starfish_studios.naturalist.common.entity.core.SleepingAnimal;
import net.minecraft.world.entity.LivingEntity;

/**
 * Naturalist-only helper for {@link SleepDebugCommands}. Kept in its own class so all references
 * to Naturalist's {@code SleepingAnimal} are isolated here — the command only touches this class
 * when {@code naturalist} is loaded, so it never triggers a class-load of a missing type.
 */
final class NaturalistSleepDebug {

    private NaturalistSleepDebug() {}

    /** True if the mob is a Naturalist {@code SleepingAnimal} (Bear, Lion, Snake). */
    static boolean isSleeper(LivingEntity mob) {
        return mob instanceof SleepingAnimal;
    }

    /** Flip the mob's sleeping flag for instant feedback; the forced-sleep deadline keeps it held. */
    static void setSleeping(LivingEntity mob, boolean sleeping) {
        if (mob instanceof SleepingAnimal sleeper) {
            sleeper.setSleeping(sleeping);
        }
    }
}
