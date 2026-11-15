package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Wave 3c sleep adapter for {@code alexsmobs:orca}: flag only ({@link EcosystemSleepVisual}, server-side, not
 * persisted), so the generic {@code EcosystemSleepGoal} has a visual channel (without it
 * {@code EcosystemSleepVisualSupport} would set the vanilla sitting pose on this {@code TamableAnimal}). The orca has no
 * pose table: the user's cachalot ruling applies (float still and level at its depth), which
 * {@code AMOrcaSleepFloatMixin} does; the closed eyes come from the synced BB asleep state on the client.
 *
 * <p>Nothing native needs clearing: its two Citadel animations (bite, tail swing) need a target, which wakes it first;
 * the breach jump ({@code OrcaAIJump}, priority 5) is behind the sleep slot (2). {@code @Pseudo}, {@code remap = false}.
 * Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityOrca", remap = false)
public abstract class AMOrcaSleepStateMixin implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }
}
