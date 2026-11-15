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
 * Wave 3a sleep adapter for {@code alexsmobs:anteater}: {@link EcosystemSleepVisual} flag (server-side, not persisted).
 * AM's server tick rolls a tongue flick ({@code ANIMATION_TOUNGE_IDLE}, 1 in 300) at any time; the nest raid leans the
 * head down ({@code LEANING_DOWN}) and the melee rears it up ({@code STANDING}). While the flag is on, the start and TAIL
 * of {@code tick} clear standing and leaning and drop the tongue flick. A reared-up or angry anteater never falls
 * asleep (species busy). The slash animations need a target, which wakes it first.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} readable + SRG {@code m_8119_} (javap
 * alexsmobs-1.22.9: {@code isStanding}, {@code setStanding}, {@code isLeaning}, {@code setLeaning}, {@code getAnimation},
 * {@code setAnimation} public and readable). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityAnteater", remap = false)
public abstract class AMAnteaterSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMAnteaterSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isStanding();

    @Shadow(remap = false)
    public abstract void setStanding(boolean standing);

    @Shadow(remap = false)
    public abstract boolean isLeaning();

    @Shadow(remap = false)
    public abstract void setLeaning(boolean leaning);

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
        if (this.isStanding()) {
            this.setStanding(false);
        }
        if (this.isLeaning()) {
            this.setLeaning(false);
        }
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityAnteater.ANIMATION_TOUNGE_IDLE) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
