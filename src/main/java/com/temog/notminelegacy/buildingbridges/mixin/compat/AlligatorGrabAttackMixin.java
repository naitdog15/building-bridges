package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorCombat;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ports AM Crocodile's grab-ride attack onto Naturalist's Alligator: on a hit, either (a) the
 * target is blocking with a shield — damage the shield's durability and stun the alligator briefly
 * instead of dealing damage (mirrors {@code EntityCrocodile.tick()}'s shield-block branch, via
 * its own {@code damageShieldFor}), or (b) if the target is narrower than the alligator, has no
 * existing passengers, and isn't sneaking, force it to ride the alligator (the actual "grab")
 * after taking normal flat damage.
 *
 * <p>Crocodile resolves this over a multi-tick lunge-animation window ({@code getAnimationTick()}
 * 5-9 of a 23-tick {@code ANIMATION_LUNGE}) because its damage/grab logic is decoupled from
 * {@code doHurtTarget()} entirely, tied instead to a Citadel {@code Animation} system Alligator
 * doesn't have (pure GeckoLib). Alligator's native {@code CloseMeleeAttackGoal} already rate-limits
 * attacks like vanilla {@code MeleeAttackGoal}, so resolving grab/shield-stun directly at the
 * moment {@code doHurtTarget} fires — instead of replicating a windowed-animation-tick system that
 * doesn't exist here — is a deliberate, simpler adaptation, not an oversight. This also means the
 * hit bypasses vanilla {@code Mob.doHurtTarget}'s own knockback/enchantment logic entirely — an
 * exact match for Crocodile, whose own override does the same (flat {@code ATTACK_DAMAGE}, no
 * knockback attribute, no enchant bonuses).
 *
 * <p>Generic dispatch mixin: {@code doHurtTarget} is declared on {@link Mob}, not on
 * {@code Alligator} itself (which never overrides it) — per this project's own documented Mixin
 * pitfall, injecting into an inherited-but-undeclared method fails at runtime, so this targets
 * {@code Mob} directly, gated by an {@code instanceof Alligator} check up front.
 *
 * <p>While the grab holds, {@code NaturalistAlligatorCombatMixin} separately keeps MixedBlessings'
 * "immobilized" effect topped up on the passenger every tick (not applied here — the grab can
 * outlast this single method call, so the top-up has to live in a per-tick hook instead).
 */
@Mixin(Mob.class)
public abstract class AlligatorGrabAttackMixin {

    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void bb$grabOrStun(Entity target, CallbackInfoReturnable<Boolean> cir) {
        if (!(((Object) this) instanceof Alligator alligator)) return;
        if (!NaturalistAlligatorToggle.on()) return;
        if (!(target instanceof LivingEntity livingTarget)) return;

        IAlligatorCombat combat = (IAlligatorCombat) alligator;
        if (combat.buildingbridges$getStunTicks() > 0) {
            cir.setReturnValue(false);
            return;
        }

        float damage = (float) alligator.getAttributeValue(Attributes.ATTACK_DAMAGE);

        if (livingTarget.isBlocking()) {
            if (livingTarget instanceof Player player) {
                bb$damageShieldFor(player, damage);
            }
            combat.buildingbridges$setStunTicks(25 + alligator.getRandom().nextInt(20));
            cir.setReturnValue(false);
            return;
        }

        boolean hurt = livingTarget.hurt(alligator.damageSources().mobAttack(alligator), damage);
        if (hurt && livingTarget.getBbWidth() < alligator.getBbWidth()
                && alligator.getPassengers().isEmpty()
                && !livingTarget.isShiftKeyDown()) {
            livingTarget.startRiding(alligator, true);
        }
        cir.setReturnValue(hurt);
    }

    @org.spongepowered.asm.mixin.Unique
    private static void bb$damageShieldFor(Player holder, float damage) {
        if (!holder.getUseItem().canPerformAction(ToolActions.SHIELD_BLOCK)) return;
        holder.awardStat(Stats.ITEM_USED.get(holder.getUseItem().getItem()));
        if (damage < 3.0F) return;
        int amount = 1 + Mth.floor(damage);
        InteractionHand hand = holder.getUsedItemHand();
        holder.getUseItem().hurtAndBreak(amount, holder, h -> {
            h.broadcastBreakEvent(hand);
            ForgeEventFactory.onPlayerDestroyItem(holder, holder.getUseItem(), hand);
        });
        if (holder.getUseItem().isEmpty()) {
            holder.setItemSlot(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            holder.playSound(SoundEvents.SHIELD_BREAK, 0.8F, 0.8F + holder.level().random.nextFloat() * 0.4F);
        }
    }
}
