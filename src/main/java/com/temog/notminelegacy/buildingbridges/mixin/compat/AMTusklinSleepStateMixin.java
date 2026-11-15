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
 * Wave 3a sleep adapter for {@code alexsmobs:tusklin}: {@link EcosystemSleepVisual} flag (server-side, not persisted).
 * AM's tick rolls a rut on grass (head down into the ground, turns grass to dirt; 1 in 70 then 1 in 3); while the flag
 * is on, TAIL of {@code tick} drops it. The gore / fling animations need a target, and the buck needs a rider; both
 * wake the tusklin first (combat_target, vehicle). A saddled tusklin may sleep (lead ruling); a rider wakes it.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} readable + SRG {@code m_8119_} (javap
 * alexsmobs-1.22.9). Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityTusklin", remap = false)
public abstract class AMTusklinSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMTusklinSleepStateMixin(EntityType<? extends Animal> type, Level level) {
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
        if (this.getAnimation() == com.github.alexthe666.alexsmobs.entity.EntityTusklin.ANIMATION_RUT) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
