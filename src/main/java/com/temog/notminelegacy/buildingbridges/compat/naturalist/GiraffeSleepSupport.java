package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Giraffe;
import net.minecraft.world.entity.Mob;

/**
 * Wave 3d: the {@code speciesBusy} predicate of the BB sleep goal on {@code naturalist:giraffe} (attached by
 * {@code NaturalistSleepBehaviorEvents}, which keeps no Naturalist import; this class is only loaded when a giraffe's
 * goal first evaluates it). True = the giraffe must not start a nap, and a running nap ends ("species busy"):
 * <ul>
 *   <li>a calf (the clips are authored for the adult rig; Naturalist's renderer halves the calf and its model scales
 *       the head 1.3; it follows its mother);</li>
 *   <li>tamed: Naturalist's own feed-to-ride taming ({@code Giraffe.getTameTicks() > 0}, public, javap 5.0pre4). The
 *       giraffe is not a {@code TamableAnimal}, so the goal's own tame guard does not see it; tamed mobs never
 *       BB-sleep. TameTicks only counts down while ridden, so a fed giraffe stays out of the sleep cycle until its
 *       ride time is used up;</li>
 *   <li>carrying a rider or riding something.</li>
 * </ul>
 */
public final class GiraffeSleepSupport {

    private GiraffeSleepSupport() {}

    public static boolean busy(Mob m) {
        if (m.isBaby()) return true;
        if (m.isVehicle() || m.isPassenger()) return true;
        return m instanceof Giraffe g && g.getTameTicks() > 0;
    }
}
