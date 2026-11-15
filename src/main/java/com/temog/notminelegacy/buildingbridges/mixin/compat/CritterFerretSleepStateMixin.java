package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * FX-33 sleep adapter: lets the generic {@code EcosystemSleepGoal} drive the CAC ferret's NATIVE sleeping
 * flag (animation {@code sleep}, null ambient sound while {@code isSleeping()}) without importing any CAC
 * class. Implements {@link EcosystemSleepVisual} on the ferret.
 *
 * <p>Shape follows {@code AMElephantBridgeMixin} (real superclass {@link TamableAnimal}, interface
 * implemented on the mixin class; the mixin constructor is discarded). The superclass lets the read go
 * through vanilla {@code LivingEntity.isSleeping()}, which the ferret overrides, so no vanilla-named
 * method has to be shadowed (CAC's override may ship under its SRG name). Only {@code setSleeping}, a
 * CAC-own name, is shadowed. {@code @Pseudo}, string target, {@code remap = false}; gated on
 * crittersandcompanions by the {@code Critter*} prefix in {@code BuildingBridgesMixinPlugin}.
 *
 * <p>UNVERIFIED against the deployed jar 2.7.1: {@code FerretEntity.setSleeping(boolean)} (public, dev tree
 * {@code FerretEntity.java:380}). A missing shadow fails this mixin at apply time; keep the mixin out of
 * the config if CAC changes it.
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.FerretEntity", remap = false)
public abstract class CritterFerretSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    protected CritterFerretSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract void setSleeping(boolean sleeping);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.setSleeping(on);
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.isSleeping();
    }
}
