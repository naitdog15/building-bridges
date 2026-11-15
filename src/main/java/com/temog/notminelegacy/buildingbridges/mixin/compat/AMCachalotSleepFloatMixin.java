package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Alex's Mobs cachalot whale sleep, user ruling 2026-11-07: a sleeping whale must NOT sink to the
 * bottom of the ocean and must not stand on its nose; it just stops, still, floating at the depth it
 * fell asleep at.
 *
 * <p>AM's own {@code EntityCachalotWhale.aiStep} (source: AlexsMobs-1.20, lines ~397-414) forces
 * {@code xRot = -90} every tick while asleep and adds a {@code -0.06} downward push until the whale is
 * 12 blocks (7 for a calf) below the surface, plus a random vertical nudge, and an upward {@code +0.06}
 * push when the air supply drops below 200. This mixin runs at the TAIL of that method and, while
 * asleep, (server) zeroes the motion and pins the Y it had when the nap began, and (both sides) levels
 * the pitch. The native "swim up to breathe" rule is left alone: below 200 air the hold is released so the
 * whale surfaces exactly as before, then holds its new depth.
 *
 * <p>Config ({@code alex-mobs-&-naturalist-sleep.toml}, [sleep]): {@code cachalotSleepFloatsInPlace}
 * (default true) and {@code cachalotCanSleep} (default true; false = the whale never enters the sleeping
 * state). Both are read at the moment of use. {@code aiStep} is a vanilla override (SRG {@code m_8107_}),
 * {@code setSleeping} is AM's own method. {@code @Pseudo}, string target, {@code require = 0}: a miss
 * leaves AM's behaviour unchanged.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCachalotWhale")
public abstract class AMCachalotSleepFloatMixin {

    /** Y the whale had when the current nap began; NaN while awake or while surfacing for air. */
    @Unique
    private double bb$sleepY = Double.NaN;

    @Inject(method = {"aiStep", "m_8107_"}, remap = false, require = 0, at = @At("TAIL"))
    private void bb$floatInPlaceWhileAsleep(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!self.isSleeping() || !AmNatSleepConfig.cachalotSleepFloatsInPlace()) {
            this.bb$sleepY = Double.NaN;
            return;
        }
        // AM sets xRot -90 each tick while asleep; keep the whale level instead.
        self.setXRot(0.0F);
        self.xRotO = 0.0F;
        if (self.level().isClientSide) {
            return;
        }
        if (self.isEyeInFluid(FluidTags.WATER) && self.getAirSupply() < 200) {
            this.bb$sleepY = Double.NaN; // native rise-to-breathe wins; re-pin at the new depth afterwards
            return;
        }
        if (Double.isNaN(this.bb$sleepY)) {
            this.bb$sleepY = self.getY();
        }
        self.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (Math.abs(self.getY() - this.bb$sleepY) > 1.0E-3D) {
            self.setPos(self.getX(), this.bb$sleepY, self.getZ());
        }
    }

    @Inject(method = "setSleeping", remap = false, require = 0, at = @At("HEAD"), cancellable = true)
    private void bb$optionalSleep(boolean sleeping, CallbackInfo ci) {
        if (sleeping && !AmNatSleepConfig.cachalotCanSleep()) {
            ci.cancel();
        }
    }
}
