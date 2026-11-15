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
 * Wave 3a sleep adapter for {@code alexsmobs:gelada_monkey}: {@link EcosystemSleepVisual} flag (server-side, not
 * persisted). AM's tick rolls a random sit (1 in 500 when still, for 200-750 ticks: the hunched sit the sleep pose must
 * not be confused with), and the groom goal sets SITTING plus {@code ANIMATION_GROOM}. While the flag is on, the start
 * and TAIL of {@code tick} clear SITTING and drop a groom animation (the groom goal itself cannot run on a sleeper: the
 * sleep goal holds MOVE/LOOK at a lower slot). The chest beat and the swipes need a target, which wakes it first.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} readable + SRG {@code m_8119_} (javap
 * alexsmobs-1.22.9: {@code isSitting}, {@code setSitting}, {@code getAnimation}, {@code setAnimation} public and
 * readable). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityGeladaMonkey", remap = false)
public abstract class AMGeladaMonkeySleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMGeladaMonkeySleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isSitting();

    @Shadow(remap = false)
    public abstract void setSitting(boolean sit);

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
        if (this.isSitting()) {
            this.setSitting(false);
        }
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityGeladaMonkey.ANIMATION_GROOM) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
