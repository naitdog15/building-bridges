package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Bears pick up bear_food_items from the ground and eat them (then adults enter love mode).
 *
 * Parental instinct: when an ADULT picks up food and a cub is nearby, it has a {@link #FEED_CHANCE}
 * chance to carry the food to the cub instead of eating it — the food stays in MAINHAND (carried in
 * the mouth, rendered at the snout) and {@code feedingCub} suppresses the taming mixin's force-eat
 * so it survives the trip; the cub heals on hand-over. The decision is made at pickup, so the
 * feature fires off normal foraging (no separate scan racing for the same item).
 *
 * Reliability guarantees match NaturalistBearDevourHoneyGoal:
 *  - eat(true) called explicitly in pickUp() — animation fires immediately.
 *  - Y-motion check removed from isInterrupted() — was causing false drops.
 *  - Approach re-paths every REPATH_INTERVAL ticks and times out after
 *    APPROACH_TIMEOUT to prevent permanent stuck-approach states.
 */
public class NaturalistBearGroundFoodGoal extends Goal {

    private static final double SEARCH_RANGE      = 10.0D;
    private static final int    SEARCH_INTERVAL   = 20;
    private static final double EAT_DIST_SQ       = 9.0D;   // 3-block pickup radius
    private static final int    REPATH_INTERVAL   = 20;
    private static final int    APPROACH_TIMEOUT  = 200;
    private static final int    CHEW_TICKS        = 38;
    private static final int    EAT_COOLDOWN      = 60;
    private static final int    INTERRUPT_COOLDOWN = 60;
    // Carry-food-to-a-cub (adult parental instinct).
    private static final double CUB_SEARCH_RANGE  = 16.0D;
    private static final double FEED_DIST_SQ      = 4.0D;   // 2-block hand-over range
    private static final float  FEED_CHANCE       = 0.33F;  // not every time
    private static final float  CUB_HEAL          = 4.0F;   // matches a cub's own food devour heal

    /** Static filter — hoisted out of canUse() so the per-scan getEntitiesOfClass call
     *  doesn't allocate a fresh capturing lambda every search tick.
     *  Items in water are excluded: FishHuntGoal (priority 1) handles those; if GroundFoodGoal
     *  targets an in-water item, the bear wades in, isInterrupted() fires, stop() drops the item
     *  back into water, and the goal restarts immediately (eatCooldown not set) → endless loop. */
    private static final Predicate<ItemEntity> FOOD_BERRY_FILTER =
        item -> item.isAlive()
            && !item.isInWater()
            && (NaturalistBearDevourHoneyGoal.isBearFood(item.getItem())
                || NaturalistBearDevourHoneyGoal.isBearBerry(item.getItem()));

    private final PathfinderMob bear;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private final IBearTameCompanion tame;

    // Phase 1
    private ItemEntity targetItem;
    private int        searchCooldown;
    private int        eatCooldown;
    private int        approachTicks;

    // Phase 2
    private boolean   pickedUp;
    private ItemStack pickedUpStack;
    private float     healthAtPickup;
    private int       chewTicks;
    private int       pickupTick;
    private boolean   environmentalInterrupt;
    private UUID      pickedUpByPlayer;

    // Deliver-to-cub mode — chosen in pickUp() instead of eating.
    private com.starfish_studios.naturalist.common.entity.Bear deliverCub;
    private boolean delivering;
    private int     deliverTicks;

    // Cub-chewing phase — after hand-off, watch the cub eat before ending the goal.
    private boolean cubChewing;
    private int     cubChewTicks;

    public NaturalistBearGroundFoodGoal(PathfinderMob bear) {
        this.bear    = bear;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) bear;
        this.tame    = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** True if at least one bear food/berry item entity is on dry ground within the foraging radius. */
    public static boolean hasFoodNearby(PathfinderMob bear) {
        double r = BearConfig.FORAGING_RADIUS.get();
        return !bear.level().getEntitiesOfClass(ItemEntity.class,
            bear.getBoundingBox().inflate(r, 4.0D, r), FOOD_BERRY_FILTER).isEmpty();
    }

    // ------------------------------------------------------------------ //

    private boolean isInterrupted() {
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return true;
        if (bear.isInWater()) {
            // Count as environmental so stop() sets eatCooldown — prevents the bear from
            // immediately retrying the same dropped item (which lands in water and would
            // be found again by canUse() as soon as searchCooldown expires, looping forever).
            environmentalInterrupt = true;
            return true;
        }
        if (bear.getHealth() < healthAtPickup) {
            LivingEntity attacker = bear.getLastHurtByMob();
            if (attacker != null && attacker.isAlive()
                    && bear.getLastHurtByMobTimestamp() > pickupTick) {
                bear.setTarget(attacker);
                environmentalInterrupt = false;
            } else {
                environmentalInterrupt = true;
            }
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ //

    @Override
    public boolean canUse() {
        // Reload recovery: a save mid-carry persists the MAINHAND food + the feedingCub flag but
        // not the live delivery state. Flagged-feeding while NOT actually delivering means the carry
        // was orphaned by a reload — drop the food back to the world and clear the flag so the adult
        // doesn't end up eating the cub's meal.
        if (tame.buildingbridges$isFeedingCub() && !delivering) {
            ItemStack hand = bear.getMainHandItem();
            if (!hand.isEmpty()) bear.spawnAtLocation(hand);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            tame.buildingbridges$setFeedingCub(false);
        }
        if (eatCooldown > 0) { eatCooldown--; return false; }
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return false;
        if (natBear.isInLove()) return false;
        if (natBear.isEating()) return false;
        // All bears (tamed or wild, any temper) forage ground food unless mid-combat.
        if (!bear.isBaby() && bear.getTarget() != null) return false;
        if (searchCooldown > 0) { searchCooldown--; return false; }
        searchCooldown = SEARCH_INTERVAL;

        List<ItemEntity> items = bear.level().getEntitiesOfClass(ItemEntity.class,
            bear.getBoundingBox().inflate(BearConfig.FORAGING_RADIUS.get(), 4.0D, BearConfig.FORAGING_RADIUS.get()),
            FOOD_BERRY_FILTER);

        ItemEntity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (ItemEntity item : items) {
            double d = bear.distanceToSqr(item);
            if (d < nearestDist) { nearestDist = d; nearest = item; }
        }
        targetItem = nearest;
        return nearest != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return false;
        if (cubChewing) return deliverCub != null && deliverCub.isAlive() && deliverCub.isBaby();
        if (delivering) {
            if (deliverCub == null || !deliverCub.isAlive() || !deliverCub.isBaby()) return false;
            return !isInterrupted();
        }
        if (!pickedUp) return targetItem != null && targetItem.isAlive();
        return !isInterrupted();
    }

    /**
     * Once the item is in-mouth (chewing), the eat is STRICT: no other goal — regardless of
     * priority — may preempt it. It can only end through {@link #canContinueToUse()}'s own
     * interrupt checks (vehicle, ordered-sit, water, damage). During the approach phase the
     * goal stays normally interruptable so the bear can react to threats before committing.
     */
    @Override
    public boolean isInterruptable() {
        return !pickedUp && !cubChewing;
    }

    @Override
    public void start() {
        // canUse() selected targetItem; reset() nulls it, so preserve it across the reset —
        // otherwise the goal "starts" with no target, never moves, and stop/start-loops forever.
        ItemEntity selected = targetItem;
        reset();
        targetItem = selected;
        if (targetItem != null) bear.getNavigation().moveTo(targetItem, 1.2D);
    }

    @Override
    public void stop() {
        bear.getNavigation().stop();
        if (delivering) {
            // Interrupted mid-carry — drop the food so it isn't lost, and lift the suppression.
            if (pickedUpStack != null && !pickedUpStack.isEmpty())
                bear.spawnAtLocation(pickedUpStack);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            tame.buildingbridges$setFeedingCub(false);
        } else if (cubChewing) {
            // Interrupted while cub is chewing — cancel the cub's eat state and drop the food.
            if (deliverCub != null && deliverCub.isAlive()) {
                deliverCub.eat(false);
                deliverCub.setSitting(false);
                deliverCub.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
        } else if (pickedUp) {
            if (pickedUpStack != null && !pickedUpStack.isEmpty())
                bear.spawnAtLocation(pickedUpStack);
            natBear.eat(false);
            natBear.setSitting(false);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        if (environmentalInterrupt) eatCooldown = INTERRUPT_COOLDOWN;
        reset();
    }

    @Override
    public void tick() {
        if (cubChewing)      cubChewTick();
        else if (delivering) deliverTick();
        else if (!pickedUp)  approachTick();
        else                 chewTick();
    }

    // ------------------------------------------------------------------ //

    private void approachTick() {
        if (targetItem == null || !targetItem.isAlive()) return;
        bear.getLookControl().setLookAt(targetItem);
        double distSq = bear.distanceToSqr(targetItem);
        if (distSq > EAT_DIST_SQ) {
            approachTicks++;
            if (approachTicks > APPROACH_TIMEOUT) {
                targetItem = null;
                eatCooldown = EAT_COOLDOWN;
                return;
            }
            if (bear.getNavigation().isDone() || approachTicks % REPATH_INTERVAL == 0)
                bear.getNavigation().moveTo(targetItem, 1.2D);
            return;
        }
        pickUp();
    }

    private void pickUp() {
        ItemStack groundStack = targetItem.getItem();
        pickedUpStack = new ItemStack(groundStack.getItem(), 1);
        groundStack.shrink(1);
        if (groundStack.isEmpty()) targetItem.discard();

        Player nearestAtPickup = bear.level().getNearestPlayer(bear, 15.0);
        pickedUpByPlayer = nearestAtPickup != null ? nearestAtPickup.getUUID() : null;
        targetItem     = null;
        healthAtPickup = bear.getHealth();
        pickupTick     = bear.tickCount;
        bear.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(pickedUpStack.getItem(), 1));

        // Parental instinct: an adult sometimes carries this food to a nearby cub instead of eating
        // it — not every time, only when a cub is around and a chance roll passes. The food stays in
        // MAINHAND (carried in the mouth, rendered at the snout); feedingCub suppresses the force-eat
        // so it survives the trip to the cub. Cubs never do this (they eat what they forage).
        com.starfish_studios.naturalist.common.entity.Bear cub = bear.isBaby() ? null : findNearestCub();
        if (cub != null && bear.getRandom().nextInt(100) < BearConfig.CUB_FEED_PERCENT.get()) {
            deliverCub   = cub;
            delivering   = true;
            deliverTicks = 0;
            tame.buildingbridges$setFeedingCub(true);
            bear.getNavigation().moveTo(cub, 1.15D);
            return;
        }

        // Otherwise eat it itself: sit + chew. Explicitly start the eat animation.
        pickedUp  = true;
        chewTicks = 0;
        bear.getNavigation().stop();
        natBear.setSitting(true);
        natBear.eat(true);
    }

    private void chewTick() {
        chewTicks++;
        if (chewTicks >= CHEW_TICKS) devour();
    }

    private void devour() {
        Player feeder = null;
        if (pickedUpByPlayer != null && bear.level() instanceof ServerLevel sl)
            feeder = sl.getPlayerByUUID(pickedUpByPlayer);

        bear.playSound(SoundEvents.PLAYER_BURP, 0.8F, 1.0F);

        if (NaturalistBearDevourHoneyGoal.isBearBerry(pickedUpStack)) {
            bear.heal(BearConfig.BERRY_HEAL.get());
            tame.buildingbridges$triggerBerried();
            if (!bear.isBaby()) {
                if (bear.getRandom().nextInt(100) < BearConfig.BERRY_SOFTEN_PERCENT.get()) {
                    tame.buildingbridges$modifyTemper(-1);
                }
                tame.buildingbridges$honeyTribute();
            }
        } else {
            if (bear.isBaby()) {
                // Cubs: heal and speed up growth. No love mode, no heart particles.
                bear.heal(BearConfig.FOOD_HEAL_ADULT.get() / 2.0F);
                ((AgeableMob) natBear).ageUp(AgeableMob.getSpeedUpSecondsWhenFeeding(-natBear.getAge()));
            } else {
                // Adults: heal, then 1-in-3 chance to enter love mode.
                // setInLove() emits heart particles internally — gating it to the roll
                // means hearts only appear when breeding actually begins.
                bear.heal(BearConfig.FOOD_HEAL_ADULT.get());
                if (bear.getRandom().nextInt(3) == 0) {
                    natBear.setInLove(feeder);
                }
            }
        }

        natBear.eat(false);
        natBear.setSitting(false);
        bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

        pickedUp         = false;
        pickedUpStack    = null;
        pickedUpByPlayer = null;
        chewTicks        = 0;
        eatCooldown      = EAT_COOLDOWN;
    }

    // ------------------------------------------------------------------ //

    /** Carry phase: walk to the target cub; hand the food over once within range. */
    private void deliverTick() {
        if (deliverCub == null || !deliverCub.isAlive() || !deliverCub.isBaby()) return; // canContinue ends it
        bear.getLookControl().setLookAt(deliverCub);
        if (bear.distanceToSqr(deliverCub) > FEED_DIST_SQ) {
            if (++deliverTicks > APPROACH_TIMEOUT) { deliverCub = null; return; } // give up → stop() drops food
            if (bear.getNavigation().isDone() || deliverTicks % REPATH_INTERVAL == 0)
                bear.getNavigation().moveTo(deliverCub, 1.15D);
            return;
        }
        feedCub();
    }

    private void feedCub() {
        // Hand-off: show hearts + item crumbs and start the cub eating animation.
        deliverCub.playSound(SoundEvents.GENERIC_EAT, 0.8F, 1.2F);
        if (bear.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.HEART,
                deliverCub.getX(), deliverCub.getY() + deliverCub.getBbHeight() * 0.9D, deliverCub.getZ(),
                5, 0.3D, 0.3D, 0.3D, 0.02D);
            if (pickedUpStack != null && !pickedUpStack.isEmpty()) {
                sl.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, pickedUpStack),
                    deliverCub.getX(), deliverCub.getY() + deliverCub.getBbHeight() * 0.6D, deliverCub.getZ(),
                    10, 0.2D, 0.2D, 0.2D, 0.05D);
            }
        }
        // Transfer the food into the cub's hand and trigger its eat + sit animation.
        deliverCub.setItemSlot(EquipmentSlot.MAINHAND, pickedUpStack != null ? pickedUpStack : ItemStack.EMPTY);
        deliverCub.setSitting(true);
        deliverCub.eat(true);
        // Adult is done carrying — clear its hand and the suppression flag.
        bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        tame.buildingbridges$setFeedingCub(false);
        // Transition: keep deliverCub alive so cubChewTick can finish the sequence.
        delivering    = false;
        pickedUpStack = null;
        cubChewing    = true;
        cubChewTicks  = 0;
    }

    /** Cub-chewing phase: parent watches the cub eat; heal + end animation after CHEW_TICKS. */
    private void cubChewTick() {
        if (deliverCub == null || !deliverCub.isAlive()) {
            cubChewing  = false;
            eatCooldown = EAT_COOLDOWN;
            return;
        }
        bear.getLookControl().setLookAt(deliverCub); // parent watches the cub eat
        if (++cubChewTicks >= CHEW_TICKS) {
            deliverCub.heal(BearConfig.CUB_HEAL_ON_FEED.get());
            deliverCub.eat(false);
            deliverCub.setSitting(false);
            deliverCub.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            deliverCub.playSound(SoundEvents.PLAYER_BURP, 0.6F, 1.4F);
            cubChewing  = false;
            deliverCub  = null;
            eatCooldown = EAT_COOLDOWN;
        }
    }

    private com.starfish_studios.naturalist.common.entity.Bear findNearestCub() {
        List<com.starfish_studios.naturalist.common.entity.Bear> cubs = bear.level().getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            bear.getBoundingBox().inflate(CUB_SEARCH_RANGE, 4.0D, CUB_SEARCH_RANGE),
            b -> b.isBaby() && b != bear && b.isAlive());
        com.starfish_studios.naturalist.common.entity.Bear nearest = null;
        double nearestDist = Double.MAX_VALUE;
        for (com.starfish_studios.naturalist.common.entity.Bear cub : cubs) {
            double d = bear.distanceToSqr(cub);
            if (d < nearestDist) { nearestDist = d; nearest = cub; }
        }
        return nearest;
    }

    // ------------------------------------------------------------------ //

    private void reset() {
        environmentalInterrupt = false;
        targetItem       = null;
        pickedUp         = false;
        pickedUpStack    = null;
        healthAtPickup   = Float.MAX_VALUE;
        pickupTick       = 0;
        chewTicks        = 0;
        pickedUpByPlayer = null;
        approachTicks    = 0;
        delivering       = false;
        deliverCub       = null;
        deliverTicks     = 0;
        cubChewing       = false;
        cubChewTicks     = 0;
    }
}
