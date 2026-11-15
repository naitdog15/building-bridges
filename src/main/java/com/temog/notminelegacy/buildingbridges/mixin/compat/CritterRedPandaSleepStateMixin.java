package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * FX-33 sleep adapter: lets the generic {@code EcosystemSleepGoal} drive the CAC red panda's NATIVE
 * sleeping flag (animation {@code sleep}, the {@code _sleeping} texture, head-look release and null
 * ambient sound while {@code isSleeping()}). See {@link CritterFerretSleepStateMixin} for the shape and
 * the reasons (real {@link TamableAnimal} superclass, read through vanilla {@code isSleeping()}, only the
 * CAC-own {@code setSleeping} shadowed).
 *
 * <p>UNVERIFIED against the deployed jar 2.7.1: {@code RedPandaEntity.setSleeping(boolean)} (public, dev
 * tree {@code RedPandaEntity.java:244}).
 */
@Pseudo
@Mixin(targets = "io.github.bonsaistudi0s.crittersandcompanions.common.entity.RedPandaEntity", remap = false)
public abstract class CritterRedPandaSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    protected CritterRedPandaSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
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
