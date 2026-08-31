package com.temog.notminelegacy.buildingbridges.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes write access to Naturalist's {@code Vulture#ticksSinceEaten} (private, no native
 * accessor) so {@code NaturalistVultureBeakFood} can reset it to 0 whenever this feature places or
 * refreshes a beak-held food stack directly via {@code setItemSlot} rather than through
 * {@code Vulture#pickUpItem} — the ONLY other place that resets it.
 *
 * <p><b>Why this matters.</b> {@code ticksSinceEaten} increments every tick in
 * {@code Vulture#aiStep()} regardless of what the mainhand actually holds, and is compared against
 * two thresholds: past 600 it silently calls {@code stack.finishUsingItem(...)} on whatever edible
 * item is currently held (no sound, no particles); between 560 and 600 it has a 10% per-tick chance
 * to play the eating sound + broadcast the item-particle burst without consuming anything. A
 * vulture that hasn't recently picked up a loose {@code ROTTEN_FLESH} item off the ground will
 * almost always already be well past 600 by the time this feature's own goals place a beak-food
 * stack via {@code setItemSlot} — which does NOT go through {@code pickUpItem} and therefore never
 * resets the counter on its own. Without this reset, the very next {@code aiStep()} tick would
 * silently devour the freshly-placed stack before this feature's own much shorter eat timer or
 * animation ever gets a chance to run. See {@code NaturalistVultureBeakFood#placeBeakFood}/
 * {@code #resetEatClock} for where this is actually called, and
 * {@code VultureConfig#BEAK_FOOD_EAT_TICKS}'s javadoc for the resulting timing margin.
 *
 * <p>{@code ticksSinceEaten} is a plain, non-final private {@code int} field DECLARED DIRECTLY on
 * {@code Vulture} (not inherited from {@code PathfinderMob}/{@code Mob}/{@code LivingEntity}), so a
 * Mixin accessor is a safe, standard use of the feature here — unlike an {@code @Inject} into an
 * inherited method (see CLAUDE.md's mixin pitfalls, and {@code NaturalistVultureCorpseStateMixin}'s
 * own warning about exactly that trap on this same entity), an accessor only needs the target
 * field to exist on the mixed-in class itself, which it does.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Vulture", remap = false)
public interface VultureTicksSinceEatenAccessor {

    @Accessor("ticksSinceEaten")
    void buildingbridges$setTicksSinceEaten(int ticksSinceEaten);
}
