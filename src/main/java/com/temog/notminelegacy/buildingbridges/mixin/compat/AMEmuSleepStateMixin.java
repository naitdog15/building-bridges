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
 * Wave 3b sleep adapter for {@code alexsmobs:emu}: implements {@link EcosystemSleepVisual} (server-side, non-persisted
 * flag), so the generic {@code EcosystemSleepGoal} has a pose channel; the look comes from the synced BB asleep state.
 *
 * <p><b>Hold-off</b> (at sleep start and TAIL of every server tick while the flag is on): AM rolls a random idle animation
 * (1 in 190 per tick while still and untargeted): {@code ANIMATION_PUZZLED} (head tilt) or {@code ANIMATION_PECK_GROUND}.
 * Both are dropped. {@code ANIMATION_SCRATCH} (attack) needs a target and the dodges come with a hit, both of which wake
 * the emu first.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG ({@code m_8119_})
 * names. Shadowed (javap alexsmobs-1.22.9, AM-own, readable): {@code getAnimation}, {@code setAnimation}; the
 * {@code ANIMATION_*} constants are public static. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityEmu", remap = false)
public abstract class AMEmuSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMEmuSleepStateMixin(EntityType<? extends Animal> type, Level level) {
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
        if (a == com.github.alexthe666.alexsmobs.entity.EntityEmu.ANIMATION_PUZZLED
                || a == com.github.alexthe666.alexsmobs.entity.EntityEmu.ANIMATION_PECK_GROUND) {
            this.setAnimation(IAnimatedEntity.NO_ANIMATION);
        }
    }
}
