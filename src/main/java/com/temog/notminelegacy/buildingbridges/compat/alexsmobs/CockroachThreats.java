package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Feature 2 (threat avoidance) — plan §1 table + §4.2. Adds the four
 * {@link CockroachThreatAvoidGoal} entries from the plan's priority table to a roach's goal
 * selector, and answers the "is a hunting Cat nearby" question the gap mixin's emergency-shelter
 * memo folds in at H4 (the same way an 8-block Spider already is). Every roach-side check here goes
 * through vanilla types ({@link IronGolem}, {@link Cat}, {@link Villager}) plus the
 * {@link CatCockroachHunter} bridge interface — never an Alex's Mobs import, matching the cat
 * mixin's own "no AM import" rule from the other direction.
 */
public final class CockroachThreats {

    private CockroachThreats() {}

    /**
     * Adds the priority 0/0/2/2 Iron-Golem/hunting-Cat/Cat/Villager {@link CockroachThreatAvoidGoal}
     * entries to {@code roach}'s goal selector, exactly per the plan's table (walk/sprint speed
     * modifiers, max distances and swarm-gating included). A no-op while
     * {@link CockroachConfig#THREAT_AVOIDANCE_ENABLED} is false.
     */
    public static void registerThreatGoals(PathfinderMob roach, GoalSelector goals) {
        if (!CockroachConfig.THREAT_AVOIDANCE_ENABLED.get()) {
            return;
        }

        goals.addGoal(0, new CockroachThreatAvoidGoal<>(roach, IronGolem.class, LivingEntity::isAlive,
                CockroachConfig.IRON_GOLEM_AVOID_DISTANCE.get().floatValue(), 1.30D, 1.60D, false));
        goals.addGoal(0, new CockroachThreatAvoidGoal<>(roach, Cat.class, CockroachThreats::isHunting,
                CockroachConfig.HUNTING_CAT_AVOID_DISTANCE.get().floatValue(), 1.40D, 1.70D, false));
        // Priority 2 "any Cat" deliberately excludes a hunting Cat (already covered, at priority 0,
        // by the entry above) so the two never both add the same Cat to the same goal selector tick.
        goals.addGoal(2, new CockroachThreatAvoidGoal<>(roach, Cat.class,
                cat -> !isHunting(cat),
                CockroachConfig.CAT_AVOID_DISTANCE.get().floatValue(), 1.25D, 1.50D, true));
        goals.addGoal(2, new CockroachThreatAvoidGoal<>(roach, Villager.class, villager -> !villager.isSleeping(),
                CockroachConfig.VILLAGER_AVOID_DISTANCE.get().floatValue(), 1.20D, 1.45D, true));
    }

    /** Any {@code Cat} within {@code radius} of {@code roach} currently hunting it, per
     *  {@link CatCockroachHunter#buildingbridges$isHuntingCockroach()}. Folded into the gap mixin's
     *  emergency-shelter memo (H4) the same way an 8-block Spider already is. */
    public static boolean isHuntingCatNearby(Mob roach, double radius) {
        AABB searchBox = roach.getBoundingBox().inflate(radius, 4.0D, radius);
        List<Cat> huntingCats = roach.level().getEntitiesOfClass(Cat.class, searchBox, CockroachThreats::isHunting);
        return !huntingCats.isEmpty();
    }

    /** True for any {@code Cat} currently hunting SOME cockroach (used by the priority-0/2 Cat
     *  avoid predicates, which don't care which roach — every roach reacts to a Cat that's hunting
     *  at all, not only one hunting it specifically, since a stalking Cat is scary to bystanders
     *  too). */
    private static boolean isHunting(LivingEntity entity) {
        return entity instanceof CatCockroachHunter hunter && hunter.buildingbridges$isHuntingCockroach();
    }
}
