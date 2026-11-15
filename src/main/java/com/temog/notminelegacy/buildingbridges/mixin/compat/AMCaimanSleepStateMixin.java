package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Wave 3c sleep adapter for {@code alexsmobs:caiman}: flag only ({@link EcosystemSleepVisual}, server-side, not
 * persisted), so the generic {@code EcosystemSleepGoal} has a pose channel (without it
 * {@code EcosystemSleepVisualSupport} would set the vanilla sitting pose on this {@code TamableAnimal}); the look comes
 * from the synced BB asleep state on the client.
 *
 * <p>Nothing native needs clearing (dev source = javap alexsmobs-1.22.9): the caiman has no random bask or idle animation
 * (its SITTING data is the tamed sit command only, and tamed caimans never BB-sleep); the bellow runs only in water,
 * through {@code CaimanAIBellow} (MOVE, priority 8, behind the sleep slot 7), and a bellowing, egg-carrying or
 * mob-holding caiman is species-busy (attach site). A separate file, the same shape as {@code AMPlatypusSleepStateMixin};
 * the existing caiman mixins (bellow move fix, nest defense, plain bite) are untouched. {@code @Pseudo},
 * {@code remap = false}. Gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCaiman", remap = false)
public abstract class AMCaimanSleepStateMixin implements EcosystemSleepVisual {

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
