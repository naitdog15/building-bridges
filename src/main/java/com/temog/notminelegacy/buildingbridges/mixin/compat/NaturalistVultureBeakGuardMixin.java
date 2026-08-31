package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistVultureBeakFood;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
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
 * <p><b>Death-drop leak closed separately.</b> {@code dropAllDeathLoot} — also declared directly on
 * {@code Vulture}, so equally legal to inject — spawns whatever is currently in the mainhand
 * regardless of which goal (if any) was running, so a bird that dies mid-carry would otherwise
 * spawn a world item still carrying our NBT marker. Stripped at HEAD, before Naturalist's own body
 * runs, so the equipment-slot spawn loop later in that method reads the now-unmarked stack.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Vulture", remap = false)
public abstract class NaturalistVultureBeakGuardMixin extends PathfinderMob {

    protected NaturalistVultureBeakGuardMixin(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "canHoldItem", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$blockVacuumWhileCarryingBeakFood(ItemStack pStack, CallbackInfoReturnable<Boolean> cir) {
        // Deliberately ignores pStack entirely -- once the mainhand holds OUR marked food, nothing
        // should be able to displace it, not just a non-matching item. See class javadoc.
        if (NaturalistVultureBeakFood.isMarkedBeakFood(this.getMainHandItem())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "dropAllDeathLoot", at = @At("HEAD"), remap = false)
    private void buildingbridges$stripBeakMarkerBeforeDeathDrop(DamageSource damageSource, CallbackInfo ci) {
        NaturalistVultureBeakFood.stripBeakMarker(this.getMainHandItem());
    }
}
