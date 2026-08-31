package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Blocks the vanilla sneak-to-dismount check while MixedBlessings' "immobilized" effect is
 * active on the rider — per explicit user request, a player gripped by a crocodilian shouldn't be
 * able to escape via the sneak key. Mouse-driven actions (attack/use item) don't route through
 * {@code wantsToStopRiding()} at all, so they're untouched and remain the only inputs that work.
 *
 * <p>{@code Player.wantsToStopRiding()} (checked every tick from {@code Player.rideTick()}) is the
 * single vanilla hook for "does the rider want off," declared directly on {@code Player} — no
 * generic-dispatch/instanceof gymnastics needed here.
 *
 * <p>No compile-time dependency on either crocodilian mod, and no modid gating: this only checks
 * whether the rider currently has the effect (via {@link MixedBlessingsEffectBridge}, a
 * registry-name lookup), not what it's riding, since the effect is only ever applied by this
 * mod's own grip-tracking code in the first place. If MixedBlessings isn't installed,
 * {@code hasImmobilized} always returns false and this mixin is a complete no-op — dismounting
 * behaves exactly as vanilla always has.
 */
@Mixin(Player.class)
public abstract class ImmobilizedDismountLockMixin {

    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void bb$blockDismountWhileGripped(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (MixedBlessingsEffectBridge.hasImmobilized(self)) {
            cir.setReturnValue(false);
        }
    }
}
