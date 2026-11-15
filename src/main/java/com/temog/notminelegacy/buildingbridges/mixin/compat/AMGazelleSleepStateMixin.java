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
 * Wave 3a sleep adapter for {@code alexsmobs:gazelle}: {@link EcosystemSleepVisual} flag (server-side, not persisted).
 * AM's server tick rolls an idle animation about every 70 ticks (ear flick, tail flick, or grass grazing on a grass
 * block); while the flag is on, TAIL of {@code tick} drops any of the three so a sleeping gazelle does not flick or
 * graze mid-nap (the pose overrides the bones at full progress anyway; this keeps the server state clean).
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} readable + SRG {@code m_8119_} (javap
 * alexsmobs-1.22.9). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityGazelle", remap = false)
public abstract class AMGazelleSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMGazelleSleepStateMixin(EntityType<? extends Animal> type, Level level) {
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
        if (a == com.github.alexthe666.alexsmobs.entity.EntityGazelle.ANIMATION_FLICK_EARS
                || a == com.github.alexthe666.alexsmobs.entity.EntityGazelle.ANIMATION_FLICK_TAIL
                || a == com.github.alexthe666.alexsmobs.entity.EntityGazelle.ANIMATION_EAT_GRASS) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
