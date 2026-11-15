package com.temog.notminelegacy.buildingbridges.mixin.compat;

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
 * Wave B2 sleep adapter for {@code alexsmobs:tasmanian_devil}: implements {@link EcosystemSleepVisual}, a
 * server-side, non-persisted flag, so the generic {@code EcosystemSleepGoal} has a pose channel on this mob. The
 * look itself is client-side, from the synced BB asleep state ({@code CacSleepClientCache}), so no new entity data.
 *
 * <p><b>Why the tick hook.</b> AM's server {@code tick()} rolls a random sit or bask (1 in 100 per tick) whenever the
 * devil stands still and plays no animation. A sleeper stands still, so without this it would keep dropping into AM's
 * sit/bask timers mid-nap. The model would fight the sleep pose, and the timers would keep clearing each other.
 * While the flag is on, TAIL of {@code tick} clears both AM flags; on sleep start they are cleared at once. AM's
 * client {@code sitProgress}/{@code baskProgress} then decay to 0 over 5 ticks, under the eased-in sleep pose.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} is listed under its readable and SRG names
 * ({@code m_8119_}, javap alexsmobs-1.22.9), same as {@code AMRaccoonBridgeMixin}. Only AM-own names are shadowed
 * ({@code setSitting}, {@code setBasking}, {@code isSitting}, {@code isBasking}: public, unobfuscated). Gated on
 * alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityTasmanianDevil", remap = false)
public abstract class AMTasmanianDevilSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMTasmanianDevilSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract void setSitting(boolean sit);

    @Shadow(remap = false)
    public abstract void setBasking(boolean basking);

    @Shadow(remap = false)
    public abstract boolean isSitting();

    @Shadow(remap = false)
    public abstract boolean isBasking();

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on) {
            this.bb$clearSitBask();
        }
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("TAIL"), remap = false, require = 0)
    private void bb$keepAwakePosesOff(CallbackInfo ci) {
        if (this.bb$sleepVisual && !this.level().isClientSide) {
            this.bb$clearSitBask();
        }
    }

    @Unique
    private void bb$clearSitBask() {
        if (this.isSitting()) {
            this.setSitting(false);
        }
        if (this.isBasking()) {
            this.setBasking(false);
        }
    }
}
