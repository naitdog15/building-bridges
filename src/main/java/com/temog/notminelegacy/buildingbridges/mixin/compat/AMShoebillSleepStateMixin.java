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
 * Wave 3b sleep adapter for {@code alexsmobs:shoebill}: implements {@link EcosystemSleepVisual} (server-side,
 * non-persisted flag), so the generic {@code EcosystemSleepGoal} has a pose channel; the look comes from the synced BB
 * asleep state.
 *
 * <p><b>Hold-off</b> (at sleep start and TAIL of every server tick while the flag is on): AM rolls
 * {@code ANIMATION_BEAKSHAKE} at random (1 in 700 per tick); it is dropped. {@code ANIMATION_FISH} only comes from
 * {@code ShoebillAIFish}, which ties the sleep slot (1) and cannot start; it is dropped too in case a fishing strike was
 * mid-way when the nap began. {@code ANIMATION_ATTACK} needs a target, which wakes the bird first. The fishing cooldown is
 * left alone: it reaches 0 during a long nap, and the bird goes fishing after it wakes.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG ({@code m_8119_})
 * names. Shadowed (javap alexsmobs-1.22.9, AM-own, readable): {@code getAnimation}, {@code setAnimation}. Gated on
 * alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityShoebill", remap = false)
public abstract class AMShoebillSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMShoebillSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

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
        Animation a = this.getAnimation();
        if (a == com.github.alexthe666.alexsmobs.entity.EntityShoebill.ANIMATION_BEAKSHAKE
                || a == com.github.alexthe666.alexsmobs.entity.EntityShoebill.ANIMATION_FISH) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
