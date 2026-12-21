package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;
import org.violetmoon.quark.content.tools.item.PickarangItem;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives Quark's {@link PickarangItem} (Pickarang + Flamerang — both are the same item class,
 * the Flamerang is only an {@code AbstractPickarang} entity variant) the Magic Boomerang's
 * charge-throw feel: a spear-style overhead charge stance instead of Quark's own instant throw.
 *
 * <p>Targets {@link Item} (the declaring class) rather than {@link PickarangItem} because
 * {@code PickarangItem} does not override {@code getUseAnimation}/{@code getUseDuration} itself
 * — it only overrides {@code use()} to throw instantly. Injecting into a method the target class
 * doesn't declare fails at runtime with Mixin 0.8.5 (no refmap), so this mirrors
 * {@link com.temog.notminelegacy.overdueoverhauls.mixin.common.WolfArmorItemEnchantMixin}
 * verbatim: target the vanilla declaring class, guard every injector with an {@code instanceof}
 * check.
 *
 * <p>The actual throw is driven entirely by Forge events
 * ({@code buildingbridges.compat.quark.QuarkPickarangChargeEvents}) — cancelling Quark's instant
 * {@code use()} via {@code PlayerInteractEvent.RightClickItem} and replacing the release behaviour
 * via {@code LivingEntityUseItemEvent.Stop}. This mixin only supplies the two values Quark's
 * {@code Item} subclass never overrides, so the vanilla "raise item overhead and hold" flow
 * (charge meter, LMB-cancel) becomes possible at all.
 *
 * <p>Only applied when Quark is present (guarded by
 * {@link com.temog.notminelegacy.buildingbridges.mixin.BuildingBridgesMixinPlugin}). The guard
 * ensures {@link PickarangItem} is never referenced when Quark is absent.
 */
@Mixin(Item.class)
public abstract class QuarkPickarangChargeMixin {

    @Inject(method = "getUseAnimation", at = @At("HEAD"), cancellable = true)
    private void temog$pickarangUseAnimation(ItemStack stack, CallbackInfoReturnable<UseAnim> cir) {
        if (!((Object) this instanceof PickarangItem)) return;
        if (!QuarkPickarangFeelToggle.onShared()) return;
        cir.setReturnValue(UseAnim.SPEAR);
    }

    @Inject(method = "getUseDuration", at = @At("HEAD"), cancellable = true)
    private void temog$pickarangUseDuration(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof PickarangItem)) return;
        if (!QuarkPickarangFeelToggle.onShared()) return;
        cir.setReturnValue(72000);
    }
}
