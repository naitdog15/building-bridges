package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Suppresses native Naturalist {@code Bear.hurt()}'s spit-on-hurt while a fish-hunt catch is
 * being carried — split out of {@code NaturalistBearTamingMixin} into its own dispatch mixin
 * because {@code hurt} is declared on vanilla {@code Animal}, not {@code Mob} (confirmed via the
 * project's TSRG mapping file), while the rest of that mixin's methods dispatch onto {@code Mob}
 * — a single {@code @Mixin} class can only have one target. See {@code
 * NaturalistAlligatorNestTargetVetoMixin}'s javadoc for why a dispatch mixin onto the vanilla
 * ancestor is required at all (Mixin's refmap AP doesn't cover a vanilla-inherited method reached
 * through a third-party class reference).
 *
 * <p>Confirmed via bytecode that {@code Bear.hurt()} unconditionally calls
 * {@code super.hurt(source, amount)} on every code path (the native spit branch is guarded, but
 * always falls through to the same single super call before returning), so a HEAD/RETURN inject
 * pair on {@code Animal} reliably brackets every Bear hurt() call.
 *
 * <p>See {@code NaturalistBearTamingMixin}'s own comment (previously inline here) for the full
 * duplication mechanism this guards against: during a fish hunt, the catch lives in both the
 * goal's {@code caughtStack} field and MAINHAND; native {@code Bear.hurt()} spits whatever is in
 * MAINHAND on every server-side hit, then the goal's own per-tick reassert refills MAINHAND from
 * {@code caughtStack} — spawning the dropped item PLUS the restored copy, a duplicate fish.
 */
@Mixin(Animal.class)
public abstract class NaturalistBearHurtMixin {

    @Unique
    private ItemStack bb$spitGuard = ItemStack.EMPTY;

    @Inject(method = "hurt", at = @At("HEAD"))
    private void bb$stashCatchBeforeHurt(DamageSource src, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (!(((Object) this) instanceof com.starfish_studios.naturalist.common.entity.Bear bear)) return;
        IBearTameCompanion tame = (IBearTameCompanion) bear;
        if (!tame.buildingbridges$participating()) return;
        if (tame.buildingbridges$isFishHunting() && !bear.getMainHandItem().isEmpty()) {
            bb$spitGuard = bear.getMainHandItem();
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void bb$restoreCatchAfterHurt(DamageSource src, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (!(((Object) this) instanceof com.starfish_studios.naturalist.common.entity.Bear bear)) return;
        if (bb$spitGuard.isEmpty()) return;
        IBearTameCompanion tame = (IBearTameCompanion) bear;
        if (bear.isDeadOrDying()) {
            // The hit was lethal — die()/dropEquipment already ran while MAINHAND was empty, so the
            // catch wasn't dropped by vanilla. Spit it out once here so a killing blow still yields
            // exactly ONE fish (matching native behaviour), never zero and never two.
            tame.buildingbridges$spitOut(bb$spitGuard);
        } else if (bear.getMainHandItem().isEmpty()) {
            // Bear survived — put the catch back. The goal's reassert then sees it present and
            // does NOT re-grab from caughtStack, so no duplicate is created.
            bear.setItemSlot(EquipmentSlot.MAINHAND, bb$spitGuard);
        }
        bb$spitGuard = ItemStack.EMPTY;
    }
}
