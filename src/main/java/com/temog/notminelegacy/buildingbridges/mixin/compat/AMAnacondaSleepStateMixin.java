package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wave 3b sleep adapter for {@code alexsmobs:anaconda}: implements {@link EcosystemSleepVisual} (server-side,
 * non-persisted flag), so the generic {@code EcosystemSleepGoal} has a pose channel; the head's look comes from the synced
 * BB asleep state on the client ({@code AMAnacondaModelSleepMixin}).
 *
 * <p><b>Loose coil</b> (brief: "loose coil like the Naturalist snakes"). The anaconda's body is seven separate
 * {@code EntityAnacondaPart} entities that the head re-places every server tick ({@code EntityAnaconda.tick}): part
 * {@code i} sits behind part {@code i-1} at yaw {@code calcPartRotation(i + 1) + ringBuffer yaw}, where
 * {@code calcPartRotation(i) = 40 * -sin(walkDist * 3 - i)} (a frozen S-wiggle when it stands still; AM's strangle adds
 * a curl term the same way). While asleep this mixin blends that private method's result towards a steady
 * {@value #COIL_DEG_PER_SEGMENT} degrees per segment, so each part turns a little further than the one before and the
 * body lies in a loose spiral (seven segments turn 40 to 280 degrees, so the tail ends beside the head without
 * crossing it). The blend eases in and out over {@value #COIL_TICKS} ticks; the client simply sees the part entities
 * move (their own position lerp smooths it). Nothing else of the multipart logic changes: heights, strangle and
 * shedding run as before, and the head itself never moves (the goal holds it still).
 * The curled tail cannot shove the head and end the nap ('moved'): AM's {@code EntityAnacondaPart.pushEntities}
 * skips the anaconda and every part, and {@code EntityAnaconda.pushEntities} skips parts (dev source = jar 1.22.9).
 *
 * <p>No idle animation to hold off; AM's anaconda has no ambient sound ({@code m_7515_} is not declared), so nothing is
 * muted. {@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG
 * ({@code m_8119_}) names; {@code calcPartRotation(I)F} is AM-own and private, readable in the shipped jar (javap
 * alexsmobs-1.22.9). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityAnaconda", remap = false)
public abstract class AMAnacondaSleepStateMixin extends Animal implements EcosystemSleepVisual {

    /** Extra yaw per body segment at full coil (degrees). */
    private static final float COIL_DEG_PER_SEGMENT = 40.0F;
    /** Ticks to curl up / straighten out. */
    private static final int COIL_TICKS = 40;

    @Unique
    private boolean bb$sleepVisual;
    /** 0 = AM's own body line, 1 = full coil. Server side only. */
    @Unique
    private float bb$coil;

    protected AMAnacondaSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("TAIL"), remap = false, require = 0)
    private void bb$stepCoil(CallbackInfo ci) {
        if (this.level().isClientSide) {
            return;
        }
        float step = 1.0F / COIL_TICKS;
        this.bb$coil = this.bb$sleepVisual ? Math.min(1.0F, this.bb$coil + step) : Math.max(0.0F, this.bb$coil - step);
    }

    @Inject(method = "calcPartRotation(I)F", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void bb$coilWhileAsleep(int i, CallbackInfoReturnable<Float> cir) {
        float c = this.bb$coil;
        if (c <= 0.0F) {
            return;
        }
        float e = c * c * (3.0F - 2.0F * c);
        cir.setReturnValue(cir.getReturnValueF() * (1.0F - e) + e * COIL_DEG_PER_SEGMENT * i);
    }
}
