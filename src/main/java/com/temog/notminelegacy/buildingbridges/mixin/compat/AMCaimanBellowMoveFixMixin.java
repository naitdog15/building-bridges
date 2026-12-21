package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes a pre-existing Alex's Mobs bug (not introduced by this mod) reported live in-game as the
 * Caiman "getting stuck and glitching on the surface": {@code CaimanAIBellow.tick()} sets an
 * explicit Y velocity every tick during its territorial bellow display, but AM's own
 * {@code AquaticMoveController.tick()} ALSO unconditionally adds its own +0.005 Y nudge every tick
 * whenever {@code isInWater()} — both write vertical velocity the same tick without checking each
 * other. {@code AquaticMoveController} already has a guard built for exactly this kind of
 * contention (it skips its own nudge and zeroes speed when
 * {@code ((ISemiAquatic) entity).shouldStopMoving()} is true), but {@code EntityCaiman}'s own
 * {@code shouldStopMoving()} override only checks {@code isSitting()} — never
 * {@code isBellowing()} — so that guard never engages during a bellow display. This mixin closes
 * that gap by also returning {@code true} while bellowing, letting {@code CaimanAIBellow} be the
 * sole authority over vertical velocity for the duration of its display — mirroring how
 * {@code EntityCrocodile.shouldStopMoving()} already defers to its own sitting/death-roll state.
 *
 * <p>Soft-target mixin extending {@code TamableAnimal} (matches {@link AMCaimanNestDefenseMixin}'s
 * established convention for this exact class) — two soft-target mixins on one AM class is already
 * precedented and build-verified safe (see {@code NaturalistAlligatorSwimMixin} alongside
 * {@code NaturalistAlligatorBridgeMixin} on Alligator).
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCaiman")
public abstract class AMCaimanBellowMoveFixMixin extends TamableAnimal {

    protected AMCaimanBellowMoveFixMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
    }

    @Inject(method = "shouldStopMoving", at = @At("RETURN"), cancellable = true, remap = false)
    private void buildingbridges$stopMovingWhileBellowing(CallbackInfoReturnable<Boolean> cir) {
        if (AmMegafaunaToggle.on() && !cir.getReturnValueZ() && ((EntityCaiman) (Object) this).isBellowing()) {
            cir.setReturnValue(true);
        }
    }
}
