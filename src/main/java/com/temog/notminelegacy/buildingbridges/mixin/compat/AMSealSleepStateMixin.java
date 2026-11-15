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
 * Wave 2 sleep adapter for {@code alexsmobs:seal}: {@link EcosystemSleepVisual} flag (server-side, non-persisted; the
 * look comes from the synced BB asleep state on the client).
 *
 * <p><b>Why the tick hook.</b> On land AM's {@code tick()} sets BASKING 1 in 15 per tick whenever the seal is not
 * basking, and {@code SealAIBask} (goal priority 0, MOVE + JUMP) then runs. The BB sleep sits at priority -1 so it can
 * start over a running bask (see {@code AlexsMobsSleepBehaviorEvents}); while the flag is on, TAIL of {@code tick}
 * clears BASKING again. The goal selector runs inside {@code super.tick()}, before AM's roll, so the next tick's bask
 * {@code canUse} always sees false, and AM's bask roll/timer never fights the sleep pose. Server only.
 *
 * <p>{@code @Pseudo}, string target, {@code remap = false}; {@code tick} under its readable and SRG names
 * ({@code m_8119_}, javap alexsmobs-1.22.9). Shadowed AM-own {@code isBasking} / {@code setBasking} (public, readable).
 * Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntitySeal", remap = false)
public abstract class AMSealSleepStateMixin extends Animal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMSealSleepStateMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract boolean isBasking();

    @Shadow(remap = false)
    public abstract void setBasking(boolean basking);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on && this.isBasking()) {
            this.setBasking(false);
        }
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }

    @Inject(method = {"tick", "m_8119_"}, at = @At("TAIL"), remap = false, require = 0)
    private void bb$keepBaskOff(CallbackInfo ci) {
        if (this.bb$sleepVisual && !this.level().isClientSide && this.isBasking()) {
            this.setBasking(false);
        }
    }
}
