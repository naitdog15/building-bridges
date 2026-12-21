package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistVultureBeakFood;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes the native-vacuum beak-food-swap defect for the vulture beak-food feature (plan a/b/c —
 * see {@code NaturalistVultureBeakFood}'s own javadoc on {@code BEAK_FOOD_MARKER_KEY} for the full
 * failure mechanism).
 *
 * <p><b>The defect, in one sentence.</b> Naturalist's own {@code Vulture.aiStep()} vacuums any
 * matching loose {@code ItemEntity} within a 1-block-inflated bounding box EVERY TICK regardless of
 * which goal is running, gated only by native {@code canHoldItem(pStack)} —
 * {@code FOOD_ITEMS.test(pStack) && !FOOD_ITEMS.test(this.getMainHandItem())}, i.e. "is the
 * INCOMING stack rotten flesh, and is the CURRENT mainhand NOT rotten flesh" — and our beak food is
 * drawn from the 47-entry {@code vulture_carrion_food} tag, of which exactly one entry (rotten
 * flesh itself) fails that second test. So ~46/47 of our placed beak-food stacks leave the
 * mainhand satisfying "not rotten flesh," meaning any loose rotten flesh drifting within a block of
 * a feeding bird gets vacuumed in and evicts our food via native {@code pickUpItem}'s
 * {@code dropItemStack} — which spawns the evicted stack with NO pickup delay, so it is silently
 * lost on the ground instead of ever being eaten.
 *
 * <p><b>Route chosen: gate {@code canHoldItem}, not {@code setCanPickUpLoot(false)}.</b> Two
 * options were considered:
 * <ol>
 *   <li>This one — inject {@code canHoldItem} to refuse any incoming item while the mainhand
 *   already carries a marked beak-food stack.</li>
 *   <li>Toggle {@code setCanPickUpLoot(false)} for the duration of the carry. Rejected:
 *   {@code canPickUpLoot} is persisted to NBT as {@code CanPickUpLoot} ({@code Mob#addAdditionalSaveData}/
 *   {@code readAdditionalSaveData}). A bird saved or chunk-unloaded mid-carry — a real, common case,
 *   since Minecraft does not guarantee any goal's {@code stop()} runs on unload — would reload with
 *   looting <b>permanently</b> disabled, a silent degradation of entirely unrelated native behaviour
 *   with no tick-based lifecycle hook that reliably repairs it. Gating {@code canHoldItem} instead
 *   touches no persisted state at all: it is a pure function of the entity's CURRENT mainhand
 *   contents, re-evaluated fresh every time it's called, so there is nothing to leak across a
 *   save/load boundary and nothing to restore on any exit path.</li>
 * </ol>
 *
 * <p><b>{@code canHoldItem} is a legal injection target.</b> {@code Vulture} declares it directly
 * (overriding {@code Mob}), so this is NOT the "{@code @Inject} into an inherited method" trap that
 * already caused a hard startup crash on this exact entity (see
 * {@code NaturalistVultureCorpseStateMixin}'s javadoc on {@code defineSynchedData}) — verified by
 * reading {@code Vulture.java} directly before writing this mixin.
 *
 * <p><b>Covers both carry sites for free.</b> This is a Vulture-level guard keyed purely on "does
 * the mainhand currently hold a marked stack," not something wired per-goal — so it automatically
 * covers {@code NaturalistVultureCorpseGoal}'s on-corpse {@code EATING} sub-phase, the whole of
 * {@code NaturalistVultureBeakFeedGoal} (descend leg included, not just its eat hold), AND the
 * brief transitional tick(s) after an abandon-with-food where native flight/wander AI is in control
 * before {@code NaturalistVultureBeakFeedGoal.canUse()} first returns true — a window neither goal
 * individually owns.
 *
 * <p><b>Normal foraging is untouched.</b> This mixin only ever fires when the mainhand carries OUR
 * marker; an empty mainhand, a stolen non-food item, or ordinary natively-foraged rotten flesh all
 * fall through to native {@code canHoldItem} unchanged, so a vulture not carrying our beak food can
 * still pick up rotten flesh exactly as before. The existing "a stolen non-food item is never
 * overwritten or eaten" behaviour is likewise untouched — it was never produced by
 * {@code canHoldItem} in the first place; it's a property of {@code NaturalistVultureCorpseGoal
 * #runFeedingCycle()}'s own mainhand-empty check on the giving side, which this mixin does not
 * touch at all.
 *
 * <p><b>Death-drop leak closed separately.</b> {@code dropAllDeathLoot} — declared on vanilla
 * {@code LivingEntity} (per this project's TSRG mapping), not on Vulture — moved to
 * {@code NaturalistVultureDeathDropMixin} (dispatches onto {@code LivingEntity} directly, with an
 * {@code instanceof Vulture} guard; confirmed via bytecode that Vulture's own
 * {@code dropAllDeathLoot()} unconditionally calls {@code super.dropAllDeathLoot()} at its very
 * first instruction, so a HEAD inject there still runs before Naturalist's own equipment-slot
 * spawn loop). {@code canHoldItem} below stays here as a plain merge: confirmed via bytecode that
 * Vulture's own {@code canHoldItem()} never calls super at all (its entire body is the
 * FOOD_ITEMS/mainhand check quoted above), so an inject on any shared vanilla ancestor would
 * never fire.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Vulture", remap = false)
public abstract class NaturalistVultureBeakGuardMixin extends PathfinderMob {

    @Shadow @Final private static Ingredient FOOD_ITEMS;

    protected NaturalistVultureBeakGuardMixin(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
    }

    /**
     * Plain merged override (not an {@code @Inject}) — see class javadoc for why: Vulture's own
     * {@code canHoldItem()} never delegates to super, so this fully re-implements its one-line
     * native body ({@code FOOD_ITEMS.test(stack) && !FOOD_ITEMS.test(this.getMainHandItem())})
     * plus our own beak-food guard, exactly matching the original inject's HEAD-cancellable
     * intent. Deliberately ignores the incoming stack entirely when the mainhand already holds
     * OUR marked food — nothing should be able to displace it, not just a non-matching item.
     */
    @Override
    public boolean canHoldItem(ItemStack stack) {
        if (com.temog.notminelegacy.buildingbridges.config.VultureConfig.bridgeEnabled()
                && NaturalistVultureBeakFood.isMarkedBeakFood(this.getMainHandItem())) {
            return false;
        }
        return FOOD_ITEMS.test(stack) && !FOOD_ITEMS.test(this.getMainHandItem());
    }
}
