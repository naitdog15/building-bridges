package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Alligator;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;

/**
 * Wave 3b/3c: the {@code speciesBusy} predicate of the BB sleep goal on {@code naturalist:alligator} (attached by
 * {@code NaturalistSleepBehaviorEvents}, which keeps no Naturalist import; this class is only loaded when an alligator's
 * goal first evaluates it). True = the alligator must not start a nap, and a running nap ends ("species busy"):
 * <ul>
 *   <li>a hatchling (the clips are authored for the adult rig; it follows its parent);</li>
 *   <li>BB-tamed or ordered to sit ({@link INaturalistAlligatorBridge}: the alligator is not a {@code TamableAnimal}, so
 *       the goal's own tame guard does not see BB's taming; tamed mobs never BB-sleep);</li>
 *   <li>carrying an egg or laying it (Naturalist's {@code LayEggGoal}, priority 1, would pre-empt the nap at once and
 *       count as a wake, again and again);</li>
 *   <li>holding a gripped victim (BB grip: the victim rides the alligator);</li>
 *   <li>deeper than {@link #SHALLOW_WATER} in water. BB removed the alligator's FloatGoal and gave it an amphibious
 *       navigator, so it does not float at the surface; it may sleep on the bank or lying in shallow water only. The
 *       goal itself already refuses a start with the eyes under water ({@code water_mode either}, "submerged").</li>
 * </ul>
 */
public final class AlligatorSleepSupport {

    /** Water deeper than this (fluid height at the feet, blocks) counts as swimming water, not a resting place. */
    public static final double SHALLOW_WATER = 0.5D;

    private AlligatorSleepSupport() {}

    public static boolean busy(Mob m) {
        if (m.isBaby()) return true;
        if (m instanceof INaturalistAlligatorBridge b && (b.buildingbridges$isTame() || b.buildingbridges$isOrderedToSit())) {
            return true;
        }
        if (m instanceof Alligator a && (a.hasEgg() || a.isLayingEgg())) return true;
        if (!m.getPassengers().isEmpty()) return true;
        return m.isInWater() && m.getFluidHeight(FluidTags.WATER) > SHALLOW_WATER;
    }
}
