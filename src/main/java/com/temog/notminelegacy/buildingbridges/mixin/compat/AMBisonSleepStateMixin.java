package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 3a sleep adapter for {@code alexsmobs:bison}: implements {@link EcosystemSleepVisual} (server-side,
 * non-persisted flag, as in wave 2), so the generic {@code EcosystemSleepGoal} has a pose channel on this mob; the look
 * comes from the synced BB asleep state on the client.
 *
 * <p><b>Hold-off</b> (at sleep start and TAIL of every server tick while the flag is on):
 * <ul>
 *   <li>AM rolls a graze ({@code ANIMATION_EAT}, 1 in 600 when still on grass; it also turns the grass to dirt): dropped.</li>
 *   <li>The herd jostle ({@code AIChargeFurthest}): a herd mate picks any bison with {@code chargeCooldown == 0} as its
 *       partner and then charges into it, which would push the sleeper and wake it. The sleeper's private
 *       {@code chargeCooldown} is held at 20 or more (so {@code isValidCharging()} is false: it is never picked, and a
 *       running partner's {@code canContinueToUse} ends), its {@code chargePartner} is cleared and charging is off.</li>
 *   <li>{@code ANIMATION_PREPARE_CHARGE} needs a target, which wakes the bison first (combat_target).</li>
 * </ul>
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG ({@code m_8119_})
 * names. Shadowed (javap alexsmobs-1.22.9, AM-own, readable): private {@code chargeCooldown}, private
 * {@code chargePartner}, public {@code isCharging}, {@code setCharging}, {@code getAnimation}, {@code setAnimation}.
 * Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityBison", remap = false)
public abstract class AMBisonSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMBisonSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    private int chargeCooldown;

    @Shadow(remap = false)
    private com.github.alexthe666.alexsmobs.entity.EntityBison chargePartner;

    @Shadow(remap = false)
    public abstract boolean isCharging();

    @Shadow(remap = false)
    public abstract void setCharging(boolean charging);

    @Shadow(remap = false)
    public abstract Animation getAnimation();

    @Shadow(remap = false)
    public abstract void setAnimation(Animation animation);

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
        if (this.chargeCooldown < 20) {
            this.chargeCooldown = 20;
        }
        this.chargePartner = null;
        if (this.isCharging()) {
            this.setCharging(false);
        }
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityBison.ANIMATION_EAT) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
