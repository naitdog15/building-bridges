package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.citadel.animation.Animation;
import com.github.alexthe666.citadel.animation.IAnimatedEntity;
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
 * Wave 2 sleep adapter for {@code alexsmobs:capuchin_monkey}: {@link EcosystemSleepVisual} flag (server-side,
 * non-persisted; the look comes from the synced BB asleep state on the client).
 *
 * <p><b>Why the tick hook.</b> AM's {@code tick()} rolls a random sit (1 in 1500) and a head-tilt animation (1 in 300
 * per tick, server side) whenever the monkey is idle. While the flag is on, TAIL of {@code tick} clears SITTING and
 * drops a head tilt that started this tick (scratch and throw come with a target, which wakes the mob first). Tamed
 * monkeys never BB-sleep, so the owner's sit and COMMAND are never touched.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG names
 * ({@code m_8119_}, javap alexsmobs-1.22.9). Shadowed AM-own names only ({@code isSitting}, {@code getAnimation},
 * {@code setAnimation}); {@code setOrderedToSit} (AM override of {@code m_21839_}) is called through the real superclass.
 * Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCapuchinMonkey", remap = false)
public abstract class AMCapuchinMonkeySleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMCapuchinMonkeySleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isSitting();

    @Shadow(remap = false)
    public abstract Animation getAnimation();

    @Shadow(remap = false)
    public abstract void setAnimation(Animation animation);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on) {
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
            this.setOrderedToSit(false);
        }
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityCapuchinMonkey.ANIMATION_HEADTILT) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
