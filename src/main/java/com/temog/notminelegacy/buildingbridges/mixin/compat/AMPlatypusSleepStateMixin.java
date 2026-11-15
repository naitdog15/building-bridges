package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Wave 3a sleep adapter for {@code alexsmobs:platypus}: flag only ({@link EcosystemSleepVisual}, server-side, not
 * persisted), so the generic {@code EcosystemSleepGoal} has a pose channel; the look comes from the synced BB asleep
 * state on the client. Nothing native needs clearing: the platypus has no random sit or idle animation; digging,
 * sensing and carrying an egg are species-busy (attach site), and it only rests on land (profile water_mode land).
 * Same shape as the wave-2 {@code AMSleepFlagAdapterMixin} (kept a separate file so wave 2 stays untouched).
 * {@code @Pseudo}, {@code remap = false}. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityPlatypus", remap = false)
public abstract class AMPlatypusSleepStateMixin implements EcosystemSleepVisual {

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
