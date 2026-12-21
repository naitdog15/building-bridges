package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import net.minecraft.core.registries.BuiltInRegistries;
import com.temog.notminelegacy.buildingbridges.compat.CrocodilianGripSupport;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents a second crocodilian (Alligator or Crocodile) from "snatching" a victim already gripped
 * by another — per explicit user request, only the mob currently holding a grip keeps it; any
 * other crocodilian that lands a grab-eligible hit on an already-gripped victim just doesn't get
 * the ride (its own native flat-damage/"bite" branch — {@code AlligatorGrabAttackMixin}'s
 * pre-existing {@code livingTarget.hurt(...)} call, or AM Crocodile's own native damage path — has
 * already run by the time {@code startRiding} is attempted, so damage still applies normally; only
 * the ride attachment is vetoed) until the original grip releases.
 *
 * <p>Both species' grab funnels through the same vanilla gateway, {@code Entity.startRiding(Entity,
 * boolean)}, called with {@code force=true} — which vanilla (see the {@code isPassenger()} ->
 * {@code stopRiding()} call at its own HEAD) uses specifically to yank a passenger off whatever
 * it's currently riding before reattaching. Generic dispatch on {@code Entity} (the actual
 * declaring class), gated by {@code this} (the would-be passenger, i.e. the victim) already having
 * a DIFFERENT crocodilian as its current vehicle — re-riding the SAME vehicle, or mounting from a
 * non-crocodilian vehicle (a boat, a horse), is left untouched.
 */
@Mixin(Entity.class)
public abstract class CrocodilianGripStealMixin {

    @Inject(
        method = "startRiding(Lnet/minecraft/world/entity/Entity;Z)Z",
        at = @At("HEAD"),
        cancellable = true
    )
    private void bb$blockGripSteal(Entity vehicle, boolean force, CallbackInfoReturnable<Boolean> cir) {
        if (!CrocodilianGripSupport.isCrocodilian(vehicle)) return;
        // Per-species master switch: the Naturalist alligator follows its own bridge, the Alex's Mobs crocodile
        // follows the megafauna bridge. Off lets the native grab behave exactly as without Building Bridges.
        boolean alligator = "naturalist".equals(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).getNamespace());
        if (!(alligator ? NaturalistAlligatorToggle.on() : AmMegafaunaToggle.on())) return;

        Entity self = (Entity) (Object) this;
        Entity currentVehicle = self.getVehicle();
        if (currentVehicle != null
                && currentVehicle != vehicle
                && CrocodilianGripSupport.isCrocodilian(currentVehicle)) {
            cir.setReturnValue(false);
        }
    }
}
