package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 3c sleep adapter for {@code alexsmobs:crocodile}: implements {@link EcosystemSleepVisual} (server-side,
 * non-persisted flag), so the generic {@code EcosystemSleepGoal} has a pose channel (without it
 * {@code EcosystemSleepVisualSupport} would set the vanilla sitting pose on this {@code TamableAnimal}); the look comes
 * from the synced BB asleep state on the client.
 *
 * <p><b>Hold-off: AM's random basking</b> (at sleep start and TAIL of every server tick while the flag is on). An untamed
 * crocodile on land with no target and no path sets its own SITTING data ({@code setOrderedToSit(true)}, AM override of
 * {@code m_21839_}) for 1000-1750 ticks whenever its private {@code baskingTimer} is 0, then cools down for 2000-2750.
 * That basking pose (mouth gaping) and the BB sleep pose must not run together, and the pending crocodilian basking pass
 * is a separate state (brief: build sleep alongside it, do not build basking). So while asleep: SITTING is cleared and
 * {@code baskingTimer} is held at -200 or lower, so a bask cannot start during the nap and can begin about 10 s after
 * waking. A tamed crocodile never BB-sleeps, so its owner's sit command is never touched.
 *
 * <p>Not held off (they need a target, which wakes the croc first, or a passenger, which is a structural wake):
 * {@code ANIMATION_LUNGE} and {@code ANIMATION_DEATHROLL}. The player ambush ({@code EntityAINearestTarget3D<Player>},
 * targetSelector 4) and every other {@code NearestAttackableTargetGoal} are gated by {@code AMSleepPreyTargetGateMixin}.
 * The existing {@code AMCrocodileGripStateMixin} on the same class is untouched (its hippo-fear flee is the reason the
 * profile's fear wake radius is 12).
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG ({@code m_8119_})
 * names. Shadowed (javap alexsmobs-1.22.9, AM-own, readable): private {@code baskingTimer}, public {@code isSitting}.
 * {@code setOrderedToSit} is called through the vanilla {@code TamableAnimal} method (remapped at build time; AM's jar
 * overrides it as {@code m_21839_}). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCrocodile", remap = false)
public abstract class AMCrocodileSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    /** Bask cooldown held while asleep (ticks; AM counts a negative timer up to 0, then may bask). */
    private static final int BASK_HOLD_TICKS = -200;

    @Unique
    private boolean bb$sleepVisual;

    protected AMCrocodileSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    private int baskingTimer;

    @Shadow(remap = false)
    public abstract boolean isSitting();

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on && !this.level().isClientSide) {
            this.bb$keepStill();
        }
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("TAIL"), remap = false, require = 0)
    private void bb$keepAwakePosesOff(CallbackInfo ci) {
        if (this.bb$sleepVisual && !this.level().isClientSide) {
            this.bb$keepStill();
        }
    }

    @Unique
    private void bb$keepStill() {
        if (this.isTame()) {
            return; // never reached (tamed crocodiles never BB-sleep); the owner's sit command stays untouched
        }
        if (this.isSitting()) {
            this.setOrderedToSit(false);
        }
        if (this.baskingTimer > BASK_HOLD_TICKS) {
            this.baskingTimer = BASK_HOLD_TICKS;
        }
    }
}
