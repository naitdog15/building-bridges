package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Two-phase honey-eating goal for the Naturalist Bear.
 *
 * Phase 1 — APPROACH: bear walks toward the nearest honey ItemEntity.
 * Phase 2 — CHEW:    item consumed immediately on arrival; bear sits and
 *                     chews for CHEW_TICKS, then devours.
 *
 * Reliability guarantees:
 *  - eat(true) is called explicitly in pickUp() — animation starts immediately,
 *    independently of when handleEating() next fires.
 *  - Y-motion check removed from isInterrupted() — false-triggers on slopes
 *    and residual walk velocity were the main cause of dropped eating events.
 *  - Approach re-paths every REPATH_INTERVAL ticks (not only on isDone) to
 *    handle items that drift or sit on different terrain heights.
 *  - Approach times out after APPROACH_TIMEOUT ticks so unreachable items
 *    don't trap the bear in permanent approach phase.
 */
public class NaturalistBearDevourHoneyGoal extends Goal {

    @SuppressWarnings("removal")
    public static final TagKey<Item> BEAR_HONEY_ITEMS =
        ItemTags.create(new ResourceLocation("buildingbridges", "bear_honey_items"));

    @SuppressWarnings("removal")
    public static final TagKey<Item> BEAR_FOOD_ITEMS =
        ItemTags.create(new ResourceLocation("buildingbridges", "bear_food_items"));

    @SuppressWarnings("removal")
    public static final TagKey<Item> BEAR_BERRY_ITEMS =
        ItemTags.create(new ResourceLocation("buildingbridges", "bear_berry_items"));

    private static final double SEARCH_RANGE      = 10.0D;
    private static final int    SEARCH_INTERVAL   = 20;
    private static final double EAT_DIST_SQ       = 9.0D;   // 3-block pickup radius
    private static final int    REPATH_INTERVAL   = 20;      // force repath every 1 s
    private static final int    APPROACH_TIMEOUT  = 200;     // give up after 10 s
    /**
     * Fire devour at tick 38 so handleEating() (which auto-stops at EAT_COUNTER > 40)
     * never consumes the MAINHAND item before we process it. goalSelector.tick() runs
     * before handleEating() in Bear.aiStep(), so EAT_COUNTER ≈ 38 at this point.
     */
    private static final int    CHEW_TICKS        = 38;
    private static final int    EAT_COOLDOWN      = 40;
    private static final int    INTERRUPT_COOLDOWN = 60;

    /** Static filter — hoisted out of canUse() so the per-scan getEntitiesOfClass call
     *  doesn't allocate a fresh capturing lambda every search tick. */
    private static final Predicate<ItemEntity> HONEY_ITEM_FILTER =
        item -> item.isAlive() && isHoneyItem(item.getItem());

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
    /**
     * Set in devour() to signal stop() that the eat completed successfully.
     * stop() fires one tick after devour() (when canContinueToUse returns false),
     * so the burp + particles are sent AFTER the tick-end entity-data flush
     * that cleared eat=false / MAINHAND=empty — ensuring they arrive at clients
     * after the eating animation has already stopped.
     */
    private boolean   devourCompleted;

    public NaturalistBearDevourHoneyGoal(PathfinderMob bear) {
        this.bear    = bear;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) bear;
        this.tame    = (IBearTameCompanion) bear;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public static boolean isHoneyItem(ItemStack stack) { return stack.is(BEAR_HONEY_ITEMS); }
    public static boolean isBearFood(ItemStack stack)  { return stack.is(BEAR_FOOD_ITEMS); }
    public static boolean isBearBerry(ItemStack stack) { return stack.is(BEAR_BERRY_ITEMS); }

    /** True if at least one honey item entity is on dry ground within the bear's foraging radius. */
    public static boolean hasHoneyNearby(PathfinderMob bear) {
        double r = BearConfig.FORAGING_RADIUS.get();
        return !bear.level().getEntitiesOfClass(ItemEntity.class,
            bear.getBoundingBox().inflate(r, 4.0D, r),
            item -> item.isAlive() && !item.isInWater() && isHoneyItem(item.getItem())).isEmpty();
    }

    // ------------------------------------------------------------------ //

    /**
     * Interruption conditions checked each chew tick.
     * Y-motion deliberately excluded: residual walk velocity and gentle slopes
     * caused false triggers even with a grace period, dropping items the bear
     * should have finished eating. Core guards (damage, water, sit) are sufficient.
     */
    private boolean isInterrupted() {
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return true;
        if (bear.isInWater()) return true;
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
        if (eatCooldown > 0)    { eatCooldown--;    return false; }
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return false;
        if (natBear.isEating()) return false; // never queue a second item mid-animation
        // No eating while targeting — the bear must not stop to forage during combat.
        // Bears that are already eating when a target appears finish first (aiStep handles that).
        if (!bear.isBaby() && bear.getTarget() != null) return false;
        // Cubs always forage ground honey regardless of tame/temper.
        // Mesmerized (IS_HONEYED) bears bypass temper reluctance — addicted and always seek more.
        // Tamed adults of all tempers can forage freely.
        // Wild adults: graduated reluctance unless mesmerized.
        if (!bear.isBaby() && !tame.buildingbridges$isTame() && !tame.buildingbridges$isHoneyed()) {
            int temper = tame.buildingbridges$getTemper();
            if (temper == 3 && bear.getRandom().nextFloat() > 0.50F) return false;
        }
        if (searchCooldown > 0) { searchCooldown--; return false; }
        searchCooldown = SEARCH_INTERVAL;

        List<ItemEntity> items = bear.level().getEntitiesOfClass(ItemEntity.class,
            bear.getBoundingBox().inflate(BearConfig.FORAGING_RADIUS.get(), 4.0D, BearConfig.FORAGING_RADIUS.get()),
            HONEY_ITEM_FILTER);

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
        return !pickedUp;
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
        if (pickedUp) {
            // Interrupted mid-eat — drop the item back.
            if (pickedUpStack != null && !pickedUpStack.isEmpty())
                bear.spawnAtLocation(pickedUpStack);
            natBear.eat(false);
            natBear.setSitting(false);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        if (devourCompleted) {
            // Eat completed normally. Send burp + happy-villager particles here (one tick AFTER
            // devour() ran) so these packets arrive at clients AFTER the entity-data batch that
            // cleared eat=false / MAINHAND=empty — eliminating the "sound before animation ends" gap.
            bear.playSound(SoundEvents.PLAYER_BURP, 0.8F, 1.0F);
            tame.buildingbridges$triggerHoneyed(); // refreshes full 600-tick countdown + particles
        }
        if (environmentalInterrupt) eatCooldown = INTERRUPT_COOLDOWN;
        reset();
    }

    @Override
    public void tick() {
        if (!pickedUp) approachTick();
        else           chewTick();
    }

    // ------------------------------------------------------------------ //

    private void approachTick() {
        if (targetItem == null || !targetItem.isAlive()) return;
        bear.getLookControl().setLookAt(targetItem);
        double distSq = bear.distanceToSqr(targetItem);
        if (distSq > EAT_DIST_SQ) {
            approachTicks++;
            if (approachTicks > APPROACH_TIMEOUT) {
                // Unreachable item — abandon and apply a short cooldown so the
                // bear doesn't immediately try the same (or another stuck) item.
                targetItem = null;
                eatCooldown = EAT_COOLDOWN;
                return;
            }
            // Re-path when done or once per second to track a drifting item.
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

        // Only attribute to the player who deliberately Q-dropped this honey (tagged by BuildingBridges.onHoneyToss).
        // Any item without that stamp — mob drops, beehive spawns, loot chests — gets null → no taming.
        CompoundTag itemData = targetItem.getPersistentData();
        pickedUpByPlayer = itemData.hasUUID("bb_honey_dropper")
            ? itemData.getUUID("bb_honey_dropper") : null;
        targetItem = null;

        pickedUp       = true;
        healthAtPickup = bear.getHealth();
        chewTicks      = 0;
        pickupTick     = bear.tickCount;

        bear.getNavigation().stop();
        natBear.setSitting(true);
        bear.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(pickedUpStack.getItem(), 1));

        // Prime IS_HONEYED immediately (no particles) so the honey overlay is visible
        // from the very first eat frame, with no gap between eating ending and IS_HONEYED
        // syncing. The full triggerHoneyed() (with particles + countdown refresh) fires
        // in stop() one tick after devour() completes.
        tame.buildingbridges$primeHoneyed();

        // Explicitly start the eat animation so it fires this tick, independently
        // of when handleEating() next evaluates the sitting+mainHand condition.
        natBear.eat(true);
    }

    private void chewTick() {
        chewTicks++;
        if (chewTicks >= CHEW_TICKS) devour();
    }

    private void devour() {
        boolean wasBottle = pickedUpStack.is(Items.HONEY_BOTTLE);
        if (wasBottle) bear.spawnAtLocation(new ItemStack(Items.GLASS_BOTTLE));

        Player feeder = null;
        if (pickedUpByPlayer != null && bear.level() instanceof ServerLevel sl)
            feeder = sl.getPlayerByUUID(pickedUpByPlayer);

        // Suppress taming if this honey came from a beehive raid (bear-side flag set by BeehiveRaidGoal).
        boolean wildHoney = tame.buildingbridges$isWildHoneyPending();
        tame.buildingbridges$clearWildHoney();

        if (!tame.buildingbridges$isTame()) {
            if (feeder != null && !wildHoney) tame.buildingbridges$attemptTame(feeder);
        } else {
            bear.heal(10.0F);
        }

        if (bear.getRandom().nextInt(100) < BearConfig.HONEY_SOFTEN_PERCENT.get()) {
            tame.buildingbridges$modifyTemper(-1);
        }
        // Grief-unlock tribute: every honey eaten counts once the grief window expires,
        // regardless of the temper roll above. The tribute is a no-op when not locked.
        tame.buildingbridges$honeyTribute();

        // Clear eat state and MAINHAND — these go into the end-of-tick entity-data batch.
        // IS_HONEYED is already true from primeHoneyed() at pickUp; no need to set it again here.
        // Burp sound + particles + countdown refresh happen in stop() one tick later, so those
        // packets arrive at clients AFTER this tick's entity-data batch has already been sent.
        natBear.eat(false);
        natBear.setSitting(false);
        bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);

        devourCompleted  = true;
        pickedUp         = false;
        pickedUpStack    = null;
        pickedUpByPlayer = null;
        chewTicks        = 0;
        eatCooldown      = EAT_COOLDOWN;
    }

    // ------------------------------------------------------------------ //

    private void reset() {
        environmentalInterrupt = false;
        devourCompleted  = false;
        targetItem       = null;
        pickedUp         = false;
        pickedUpStack    = null;
        healthAtPickup   = Float.MAX_VALUE;
        pickupTick       = 0;
        chewTicks        = 0;
        pickedUpByPlayer = null;
        approachTicks    = 0;
    }
}
