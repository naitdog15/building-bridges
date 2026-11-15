package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 3c: a BB-sleeping Alex's Mobs orca floats still and level at the depth it fell asleep at. Same ruling and
 * same shape as {@link AMCachalotSleepFloatMixin} (user ruling 2026-11-07 for the cachalot, applied to the orca by the
 * wave-3 scope rulings: marine mammal, never sink or tilt).
 *
 * <p>Why it is needed: the sleep goal stops the navigation and the inputs, but the orca still drifts. Its
 * {@code MoveHelperController} adds {@code +0.005} upward motion every tick in water and its {@code travel} adds
 * {@code -0.005} when it has no target; it keeps whatever pitch it had when the nap began ({@code ModelOrca} draws the
 * body at the entity's {@code xRot}); a drift of more than 3 blocks would end the nap ({@code moved_water}). So at the
 * TAIL of {@code EntityOrca.tick} (declared by AM; the orca does not override {@code aiStep}, so the cachalot's
 * {@code aiStep} hook would not apply here), while BB's goal has it asleep (server: {@link CacSleepSync#isAsleep}), this
 * zeroes the motion, pins the Y it had when the nap began, and levels the pitch. The pitch syncs to clients with the
 * normal rotation packets, so no client code is needed.
 *
 * <p>Air: the orca breathes air (4800 ticks, {@code canBreatheUnderwater} false). Below 200 air with its eyes under
 * water the hold is released, exactly as for the cachalot, and AM's own {@code BreathAirGoal} (priority 0) pre-empts the
 * sleep goal (a wake), so it surfaces as before.
 *
 * <p>Config ({@code alex-mobs-&-naturalist-sleep.toml}, [sleep]): {@code orcaSleepFloatsInPlace} (default true), read at
 * the moment of use. {@code tick} under its readable and SRG ({@code m_8119_}) names (javap alexsmobs-1.22.9).
 * {@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}: a miss leaves the orca drifting as AM
 * moves it. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityOrca", remap = false)
public abstract class AMOrcaSleepFloatMixin {

    /** Y the orca had when the current nap began; NaN while awake or while released for air. */
    @Unique
    private double bb$sleepY = Double.NaN;

    @Inject(method = {"tick", "m_8119_"}, remap = false, require = 0, at = @At("TAIL"))
    private void bb$floatInPlaceWhileAsleep(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (self.level().isClientSide) {
            return;
        }
        if (!CacSleepSync.isAsleep(self) || !AmNatSleepConfig.orcaSleepFloatsInPlace() || !self.isInWater()) {
            this.bb$sleepY = Double.NaN;
            return;
        }
        if (self.isEyeInFluid(FluidTags.WATER) && self.getAirSupply() < 200) {
            this.bb$sleepY = Double.NaN; // native rise-to-breathe wins
            return;
        }
        self.setXRot(0.0F);
        self.xRotO = 0.0F;
        if (Double.isNaN(this.bb$sleepY)) {
            this.bb$sleepY = self.getY();
        }
        self.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (Math.abs(self.getY() - this.bb$sleepY) > 1.0E-3D) {
            self.setPos(self.getX(), this.bb$sleepY, self.getZ());
        }
    }
}
