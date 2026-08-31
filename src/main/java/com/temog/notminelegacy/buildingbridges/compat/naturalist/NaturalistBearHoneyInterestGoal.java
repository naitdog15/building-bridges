package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Proximity grab goal for untamed Naturalist Bears.
 *
 * The sniffing animation and movement toward the player are already handled by
 * Naturalist's native BearTemptGoal — which we extend to cover all bear_honey_items
 * via the naturalist:bear_tempt_items tag override in our data pack.
 *
 * This goal's only job: when the bear has closed to grab range while the player
 * holds a honey item, fire a one-shot swipe → damage → optional steal → eat.
 *
 * No MOVE or LOOK flags — intentional. The goal claims no movement flags so it
 * never conflicts with BearTemptGoal (MOVE) or any other locomotion goal. It fires
 * opportunistically when the proximity condition is already satisfied.
 *
 * Boldness (0.0–1.0, derived from entity UUID) determines whether a given bear
 * will ever attempt a grab. Low-boldness bears sniff and follow but never grab.
 */
public class NaturalistBearHoneyInterestGoal extends Goal {

    /** Playful swipe — 1 heart. */
    private static final float  GRAB_DAMAGE   = 2.0f;
    /** Base steal probability, scaled by boldness. */
    private static final float  STEAL_BASE    = 0.30f;
    /** Ticks between grab attempts (prevents rapid re-trigger). */
    private static final int    GRAB_COOLDOWN = 200;
    /** Ticks the bear chews a stolen item before swallowing it (then MAINHAND is cleared). */
    private static final int    STEAL_CHEW_TICKS = 38;

    private final PathfinderMob bear;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private final IBearTameCompanion tame;

    private static final int SCAN_INTERVAL = 10; // ticks between player-proximity checks

    private Player  target;
    private boolean grabFired;
    private int     cooldown;
    private int     scanInterval;
    /** ≥0 while chewing a stolen item; -1 when idle. Drives the eat-end + MAINHAND cleanup. */
    private int     chewTicks = -1;

    public NaturalistBearHoneyInterestGoal(PathfinderMob bear) {
        this.bear    = bear;
        this.natBear = (com.starfish_studios.naturalist.common.entity.Bear) bear;
        this.tame    = (IBearTameCompanion) bear;
        // No flags — this goal doesn't control movement or look.
        // setFlags is intentionally omitted.
    }

    // ------------------------------------------------------------------ //
    //  Goal lifecycle
    // ------------------------------------------------------------------ //

    @Override
    public boolean canUse() {
        if (bear.isBaby()) return false; // cubs have no temperament — they never grab from players
        if (cooldown > 0) { cooldown--; return false; }
        if (tame.buildingbridges$isTame()) return false;
        // Throttle the expensive getNearestPlayer scan to every SCAN_INTERVAL ticks.
        if (scanInterval-- > 0) return false;
        scanInterval = SCAN_INTERVAL;
        // Temper 3 only: gentle-bold mix — sniff then opportunistic swipe.
        // Temper 1-2: too timid. Temper 4-5: outright aggressive (handled by HoneyAggroTargetGoal).
        if (tame.buildingbridges$getTemper() != 3) return false;
        if (tame.buildingbridges$getBoldness() <= 0.3f) return false;
        if (natBear.isSleeping() || natBear.isEating() || natBear.isAngry()
                || bear.isVehicle()) return false;
        // Bear must already be sniffing — BearTemptGoal sets this once it's
        // actively following the honey-holding player. Ensures tempt happens first.
        if (!natBear.isSniffing()) return false;

        Player p = bear.level().getNearestPlayer(bear, 3.0);
        if (p == null || !p.isAlive()) return false;
        if (!holdingHoney(p)) return false;
        // Boldness roll — not every bold bear grabs every encounter
        float boldness = tame.buildingbridges$getBoldness();
        if (bear.getRandom().nextFloat() > boldness * 0.85f + 0.15f) return false;

        target = p;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        // Stay active only while chewing a stolen item. Grabs that stole nothing end at once.
        return grabFired && chewTicks >= 0;
    }

    @Override
    public void start() {
        grabFired = false;
        fireGrab();
    }

    @Override
    public void stop() {
        // Safety net: never leave a stolen item stuck in MAINHAND — that pins isEating() (and
        // thus the honey overlay) on indefinitely.
        if (chewTicks >= 0) endChew();
        cooldown  = GRAB_COOLDOWN;
        grabFired = false;
        target    = null;
    }

    @Override
    public void tick() {
        // Drive the chew so the eat actually ends and MAINHAND is cleared.
        if (chewTicks >= 0 && ++chewTicks >= STEAL_CHEW_TICKS) {
            endChew();
        }
    }

    /** End the stolen-item eat: stop the animation and clear the honey item from MAINHAND. */
    private void endChew() {
        natBear.eat(false);
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(bear.getMainHandItem())) {
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        chewTicks = -1;
    }

    // ------------------------------------------------------------------ //
    //  Grab logic
    // ------------------------------------------------------------------ //

    private void fireGrab() {
        grabFired = true;
        tame.buildingbridges$setGrabbing(true); // 8-tick IS_GRABBING → attackPredicate plays ATTACK

        target.hurt(bear.damageSources().mobAttack(bear), GRAB_DAMAGE);

        InteractionHand hand = honeyHand(target);
        float boldness = tame.buildingbridges$getBoldness();
        if (hand != null && bear.getRandom().nextFloat() < STEAL_BASE + boldness * 0.45f) {
            steal(hand);
        }
    }

    private void steal(InteractionHand hand) {
        ItemStack held = target.getItemInHand(hand);
        if (held.isEmpty() || !held.is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS)) return;

        boolean wasBottle = held.is(Items.HONEY_BOTTLE);
        held.shrink(1);
        if (wasBottle) bear.spawnAtLocation(new ItemStack(Items.GLASS_BOTTLE));

        bear.setItemSlot(EquipmentSlot.MAINHAND,
                new ItemStack(wasBottle ? Items.HONEY_BOTTLE : Items.HONEYCOMB));
        natBear.eat(true);
        chewTicks = 0; // begin chew — tick() ends the eat and clears MAINHAND
        tame.buildingbridges$triggerHoneyed();
        bear.playSound(SoundEvents.PLAYER_BURP, 0.6f, 1.2f);
        // Grabbing from a held hand is not a taming event — only player Q-dropped honey tames.
    }

    // ------------------------------------------------------------------ //
    //  Helpers
    // ------------------------------------------------------------------ //

    private static boolean holdingHoney(Player p) {
        return p.getItemInHand(InteractionHand.MAIN_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS)
            || p.getItemInHand(InteractionHand.OFF_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS);
    }

    private static InteractionHand honeyHand(Player p) {
        if (p.getItemInHand(InteractionHand.MAIN_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS))
            return InteractionHand.MAIN_HAND;
        if (p.getItemInHand(InteractionHand.OFF_HAND).is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS))
            return InteractionHand.OFF_HAND;
        return null;
    }
}
