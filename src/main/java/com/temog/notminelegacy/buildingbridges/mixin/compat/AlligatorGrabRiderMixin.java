package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.GripEjectionSupport;
import com.temog.notminelegacy.buildingbridges.compat.GripSeatSafety;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorCombat;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Jaw-offset passenger seating + periodic bleed damage for a grabbed victim (see
 * {@link AlligatorGrabAttackMixin} for the grab trigger itself), ported verbatim from
 * {@code EntityCrocodile.positionRider} — 2-block radius offset computed from body yaw (with the
 * body yaw itself flipped 180 deg while carrying, so the victim reads as held out in front rather
 * than behind), 2 damage every 40 ticks.
 *
 * <p>Generic dispatch onto {@code Entity} (declares {@code positionRider}), gated by
 * {@code instanceof Alligator}, since Alligator itself never overrides riding/seating.
 * {@code getControllingPassenger()} needs no override — {@code Entity}'s own default already
 * returns {@code null} (Alligator never opts into rider control), matching Crocodile's identical
 * override exactly.
 *
 * <p><b>Terrain safety gate:</b> the offset math is a blind teleport (matches AM's own Crocodile
 * verbatim, which has the identical gap) with no awareness of solid blocks. Alligators live right
 * next to the terrain most likely to trigger it — shorelines, riverbanks, cave walls — so the
 * computed seat can land the victim inside solid blocks: a suffocation trap with no way out, since
 * {@code ImmobilizedDismountLockMixin} (guarding via MixedBlessings' "immobilized" effect)
 * deliberately blocks sneak-to-dismount for the whole grip duration. This method runs every tick
 * regardless of whether the alligator is moving (vanilla
 * calls {@code positionRider} unconditionally each tick a passenger exists), so checking here is a
 * standing guarantee, not a one-time spawn check: if the computed seat would actually suffocate
 * the victim ({@link GripSeatSafety#wouldSuffocateAt} — vanilla's own {@code isInWall()} criterion,
 * not a blanket "any collision anywhere in the body" check), the grip is forced open (mirrors the
 * existing low-health ejection in {@code NaturalistAlligatorCombatMixin}) instead of ever placing
 * the victim there. See {@code GripSeatSafety}'s own doc for why the earlier, stricter blanket
 * check was replaced — it broke Alligator's own water dragging the same way it broke Crocodile's.
 */
@Mixin(Entity.class)
public abstract class AlligatorGrabRiderMixin {

    @Unique private int bb$grabTimer = 0;

    @Inject(
        method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
        at = @At("HEAD"),
        cancellable = true
    )
    private void bb$jawOffsetSeat(Entity passenger, Entity.MoveFunction moveFunc, CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator alligator)) return;
        if (!NaturalistAlligatorToggle.on()) return;
        if (!alligator.hasPassenger(passenger)) return;

        if (!alligator.getPassengers().isEmpty()) {
            alligator.yBodyRot = Mth.wrapDegrees(alligator.getYRot() - 180F);
        }

        float radius = 2F;
        float angle = alligator.yBodyRot * Mth.DEG_TO_RAD;
        double extraX = radius * Mth.sin((float) (Math.PI + angle));
        double extraZ = radius * Mth.cos(angle);
        double seatX = alligator.getX() + extraX;
        double seatY = alligator.getY() + 0.1D;
        double seatZ = alligator.getZ() + extraZ;

        if (GripSeatSafety.wouldSuffocateAt(passenger, seatX, seatY, seatZ)) {
            passenger.stopRiding();
            // Without this, the alligator's target field is untouched by stopRiding() and its
            // attack goal — freed the instant isVehicle() goes false — could immediately re-chase
            // and re-grab the same victim from the same spot, walling them right back in.
            if (!alligator.level().isClientSide() && passenger instanceof LivingEntity fleeFrom) {
                ((IAlligatorCombat) alligator).buildingbridges$activateFlee(fleeFrom, GripEjectionSupport.FLEE_DURATION_TICKS);
            }
            ci.cancel();
            return;
        }

        passenger.setPos(seatX, seatY, seatZ);

        bb$grabTimer++;
        if (alligator.isAlive() && bb$grabTimer % 40 == 0) {
            passenger.hurt(alligator.damageSources().mobAttack(alligator), 2F);
        }
        ci.cancel();
    }
}
