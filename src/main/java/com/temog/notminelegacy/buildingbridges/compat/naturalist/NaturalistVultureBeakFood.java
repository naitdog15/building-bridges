package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.mixin.compat.VultureTicksSinceEatenAccessor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Shared "place/finish a visible beak-held food stack" contract for the vulture beak-food feature
 * (plan (a)/(b)/(c)) — used by both {@link NaturalistVultureCorpseGoal} (perched, on-corpse eating)
 * and {@link NaturalistVultureBeakFeedGoal} (carried-food landing after an interrupted meal), so
 * the two goals share one exact consumption contract instead of two independently-drifting copies.
 *
 * <p><b>Public, not package-private.</b> This used to be package-private ("both consumers live in
 * this same package, and nothing outside it needs this") until the native-vacuum-swap defect fix:
 * {@code NaturalistVultureBeakGuardMixin} (in {@code buildingbridges.mixin.compat}) now also reads
 * {@link #isMarkedBeakFood} / calls {@link #stripBeakMarker}, so both the class and the two marker
 * methods must be visible cross-package. Everything else about the "same package, shared contract"
 * reasoning above is unchanged.
 */
public final class NaturalistVultureBeakFood {

    /**
     * NBT marker stamped onto a stack the instant this feature places it in the beak, and stripped
     * the instant this feature finishes eating it — see {@link #placeBeakFood} / {@link
     * #finishBeakFood}. Exists to fix a real defect: Naturalist's own {@code Vulture.aiStep()}
     * vacuums any matching loose {@code ItemEntity} within a 1-block-inflated bounding box EVERY
     * TICK, regardless of which goal is running, and its native {@code canHoldItem(pStack)} only
     * ever checks {@code FOOD_ITEMS.test(pStack) && !FOOD_ITEMS.test(mainHand)} — i.e. "is the
     * INCOMING item rotten flesh, and is the CURRENT mainhand item not rotten flesh". Since our
     * beak food is drawn from the 47-entry {@code vulture_carrion_food} tag (only one entry of
     * which — rotten flesh itself — passes that native test), holding almost any of our food
     * satisfies "mainhand is not rotten flesh," so a stray rotten-flesh {@code ItemEntity} drifting
     * within a block of a feeding bird (a zombie drop, gore from a second corpse, even another
     * vulture's own {@code CorpseEntity.dropVultureGore()} output) would get vacuumed in, evicting
     * our placed food via {@code pickUpItem}'s {@code dropItemStack} — which spawns it with NO
     * pickup delay — and silently defeating the whole "the meat is consumed" feature.
     *
     * <p>{@code NaturalistVultureBeakGuardMixin} injects into {@code Vulture#canHoldItem} (declared
     * directly on {@code Vulture}, a legal, non-inherited injection target) and returns {@code
     * false} outright whenever the CURRENT mainhand item carries this marker, regardless of what
     * the incoming stack is. This narrowly targets only stacks this feature itself placed — a
     * stolen non-food item (native {@code VultureAttackGoal} theft) is never marked, so that
     * existing "never overwritten or eaten" behaviour is completely untouched, and ordinary
     * unmarked rotten-flesh foraging is completely untouched too.
     *
     * <p><b>Leak hazard, and how it's closed.</b> If this NBT tag ever escaped onto a world item a
     * player could pick up, it would be inert clutter (nothing outside this feature ever reads it),
     * but {@link #stripBeakMarker} is still called at both natural exits so no dropped/looted item
     * ever carries it: (1) {@link #finishBeakFood} strips it from the held stack before finishing
     * the eat — covering the ordinary swallow path and any partial-stack remainder; (2) {@code
     * NaturalistVultureBeakGuardMixin} also strips it at the HEAD of {@code Vulture#dropAllDeathLoot}
     * (also declared directly on {@code Vulture}) — covering a bird that dies mid-carry, since
     * {@code dropAllDeathLoot} spawns whatever is currently in the mainhand regardless of which
     * goal (if any) was running.
     */
    public static final String BEAK_FOOD_MARKER_KEY = "BuildingBridgesBeakFood";

    private NaturalistVultureBeakFood() {}

    /** True if {@code stack} carries {@link #BEAK_FOOD_MARKER_KEY} — see that field's own javadoc. */
    public static boolean isMarkedBeakFood(ItemStack stack) {
        return !stack.isEmpty() && stack.hasTag() && stack.getTag().getBoolean(BEAK_FOOD_MARKER_KEY);
    }

    /** Removes {@link #BEAK_FOOD_MARKER_KEY} from {@code stack} if present. Safe to call on any stack. */
    public static void stripBeakMarker(ItemStack stack) {
        if (!stack.isEmpty() && stack.hasTag()) {
            stack.getTag().remove(BEAK_FOOD_MARKER_KEY);
        }
    }

    /**
     * Generic "is there real food in the beak right now" check — deliberately matches
     * {@code Vulture.aiStep()}'s own {@code stack.getItem().isEdible()} test rather than tracking a
     * separate "did WE place this" flag. This is intentional, not a shortcut: a stray edible item a
     * vulture happens to be holding for any other reason (e.g. a stolen food item via native
     * {@code VultureAttackGoal} theft) should be treated identically for plan (c)'s "carrying food
     * in normal AI → land and eat" behaviour, exactly as native code already would eventually do
     * unassisted on its own much slower timer. It is never used to gate anything that could
     * duplicate an item — see {@link NaturalistVultureCorpseGoal#runFeedingCycle()}'s own
     * mainhand-empty check for the actual anti-overwrite/anti-duplication gate on the giving side.
     */
    static boolean hasCarriedFood(Vulture vulture) {
        ItemStack stack = vulture.getMainHandItem();
        return !stack.isEmpty() && stack.getItem().isEdible();
    }

    /**
     * Places {@code stack} into the vulture's mainhand for rendering (Naturalist's own
     * {@code VultureRenderer#renderRecursively} already special-cases the {@code held_item} bone to
     * draw whatever is in {@code EquipmentSlot.MAINHAND} — no BuildingBridges-side render layer is
     * needed) and resets the native auto-eat clock. Callers are responsible for only ever calling
     * this when the mainhand is already empty — never overwrite a stolen item, and never overwrite
     * an already-placed beak-food stack.
     *
     * <p>Stamps {@link #BEAK_FOOD_MARKER_KEY} onto {@code stack} before equipping it — see that
     * field's own javadoc for the native-vacuum-swap defect this exists to fix. The marker stays on
     * for the entire carry, across both {@code NaturalistVultureCorpseGoal}'s on-corpse eating and
     * {@code NaturalistVultureBeakFeedGoal}'s whole carry-and-land episode, until {@link
     * #finishBeakFood} strips it.
     */
    static void placeBeakFood(Vulture vulture, ItemStack stack) {
        stack.getOrCreateTag().putBoolean(BEAK_FOOD_MARKER_KEY, true);
        vulture.setItemSlot(EquipmentSlot.MAINHAND, stack);
        resetEatClock(vulture);
    }

    /**
     * Re-arms {@code Vulture#ticksSinceEaten} at 0 — see {@link VultureTicksSinceEatenAccessor}'s
     * own javadoc for the full race this prevents. Safe to call every tick; it is a single field
     * write. {@link NaturalistVultureBeakFeedGoal} calls this every tick of its descent leg as a
     * belt-and-braces measure against an unusually long search for a landing spot.
     */
    static void resetEatClock(Vulture vulture) {
        if (vulture instanceof VultureTicksSinceEatenAccessor accessor) {
            accessor.buildingbridges$setTicksSinceEaten(0);
        }
    }

    /**
     * Mirrors native {@code Vulture.aiStep()}'s own eat contract (eating sound + the item-particle
     * burst {@code Vulture.handleEntityEvent} already implements for entity event byte 45 +
     * {@code stack.finishUsingItem(level, mob)}), combined into one deterministic call instead of
     * native's own two-branch probabilistic split — this feature owns its own timing entirely (see
     * {@code VultureConfig#BEAK_FOOD_EAT_TICKS}), so there is no need to reproduce native's
     * "sound-only near the threshold, then silently consume" quirk.
     *
     * <p>Uses {@code SoundEvents.GENERIC_EAT} directly rather than calling the protected
     * {@code LivingEntity#getEatingSound(ItemStack)} — this class isn't a {@code Vulture} subclass
     * so it cannot call that protected method, and reaching it via a Mixin {@code @Invoker} would
     * revisit the exact "inherited method" hazard {@code VultureTicksSinceEatenAccessor}'s own
     * javadoc calls out (accessors are safe for a field/method the target class DECLARES itself;
     * {@code getEatingSound} is inherited from {@code LivingEntity}, never overridden by
     * {@code Vulture}). {@code GENERIC_EAT} is exactly what that inherited default returns for any
     * mob that doesn't override it — Vulture doesn't — so this is byte-for-byte what the native
     * call would resolve to today, not an approximation.
     *
     * <p>No-ops harmlessly if the mainhand is already empty (defensive; should not happen given how
     * callers use this).
     */
    static void finishBeakFood(Vulture vulture) {
        ItemStack stack = vulture.getItemBySlot(EquipmentSlot.MAINHAND);
        if (stack.isEmpty()) return;

        // Strip BEFORE finishUsingItem, not after: for a >1-count stack, finishUsingItem shrinks
        // and returns the SAME object rather than a fresh one, so stripping first guarantees the
        // marker is gone from whatever ends up back in the mainhand either way (fully consumed, a
        // decremented remainder, or a container item like a bowl).
        stripBeakMarker(stack);

        vulture.playSound(SoundEvents.GENERIC_EAT, 1.0F, 1.0F);
        vulture.level().broadcastEntityEvent(vulture, (byte) 45);

        ItemStack finished = stack.finishUsingItem(vulture.level(), vulture);
        vulture.setItemSlot(EquipmentSlot.MAINHAND, finished);
    }
}
