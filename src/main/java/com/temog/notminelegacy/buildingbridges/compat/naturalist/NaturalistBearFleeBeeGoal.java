package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.animal.Bee;

import java.util.function.Predicate;

/**
 * Temper-gated bee avoidance — applies to both wild and tamed adult bears.
 *
 * GENTLE  (1) — flees ALL bees, angry or not. Just terrified.
 * CALM    (2) — flees angry bees only.
 * NEUTRAL (3) — 50/50 per angry-bee encounter: flee OR fight back (sets bee as target).
 * HOSTILE (4) — unphased; attacks the stinger. Never flees.
 * FERAL   (5) — same as HOSTILE.
 *
 * Commanded sit always holds. Performance: entity scan throttled to once per second.
 */
public class NaturalistBearFleeBeeGoal extends AvoidEntityGoal<Bee> {

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private int scanCooldown = 0;

    public NaturalistBearFleeBeeGoal(PathfinderMob bear) {
        // 5-param constructor — scans for nearest Bee of any kind within 14 blocks.
        // Angry/non-angry filtering is done per-temper in canUse().
        super(bear, Bee.class, 14.0f, 1.0D, 1.4D);
        this.bear    = bear;
        this.tame    = (IBearTameCompanion) bear;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) bear;
    }

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false;
        // Commanded sit overrides flee regardless of temper.
        if (tame.buildingbridges$isOrderedToSit()) return false;

        BearTemper temper = BearTemper.fromValue(tame.buildingbridges$getTemper());

        // HOSTILE and FERAL are unphased — they fight back, never flee.
        if (temper.isAtLeast(BearTemper.HOSTILE)) return false;

        // Throttle the expensive entity scan to once per second.
        if (--scanCooldown > 0) return false;
        scanCooldown = 20;

        // Let AvoidEntityGoal find the nearest Bee (any bee — anger checked below).
        if (!super.canUse() || this.toAvoid == null) return false;

        // Failsafe: angry bee + live cub nearby → fight regardless of temper.
        // The event system should already have set FERAL (5), but this catches any timing gap
        // and handles the case where a bee is actively threatening a cub mid-encounter.
        if (this.toAvoid.isAngry() && hasCubNearby()) {
            bear.setTarget(this.toAvoid);
            return false;
        }

        return switch (temper) {
            // GENTLE — terrified of all bees, angry or not.
            case GENTLE -> true;

            // CALM — only flees angry bees.
            case CALM -> this.toAvoid.isAngry();

            // NEUTRAL — reacts only AFTER being stung (learned the stinger hurts).
            // "I won't try that again" (50%) → flee.
            // "I'm getting payback" (50%) → fight the nearest angry bee.
            // Bee just passing by with no sting record → bear is indifferent.
            case NEUTRAL -> {
                if (!(bear.getLastHurtByMob() instanceof Bee)) yield false;
                if (bear.getLastHurtByMobTimestamp() <= bear.tickCount - 100) yield false;
                if (!this.toAvoid.isAngry()) yield false;
                if (bear.getRandom().nextFloat() < 0.5f) {
                    bear.setTarget(this.toAvoid);
                    yield false;
                }
                yield true;
            }

            default -> false;
        };
    }

    @Override
    public void start() {
        // Break a voluntary/eat sit so the bear can move; commanded sit already blocked above.
        if (natBear.isSitting() && !tame.buildingbridges$isOrderedToSit()) {
            natBear.setSitting(false);
        }
        super.start();
    }

    /** Static filter — hoisted so hasCubNearby()'s scan allocates no fresh lambda per call. */
    private static final Predicate<com.starfish_studios.naturalist.common.entity.Bear> CUB_FILTER =
        e -> e.isBaby() && e.isAlive();

    private boolean hasCubNearby() {
        // 16-block inflate matches the aiStep cub-proximity scan radius.
        return !bear.level().getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            bear.getBoundingBox().inflate(16.0, 8.0, 16.0),
            CUB_FILTER
        ).isEmpty();
    }
}
