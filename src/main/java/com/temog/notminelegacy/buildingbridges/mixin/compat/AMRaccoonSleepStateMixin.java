package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSleepVisual;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Wave B2 sleep adapter for {@code alexsmobs:raccoon}: implements {@link EcosystemSleepVisual} so the generic
 * {@code EcosystemSleepGoal} has a pose channel on this mob. Without it, {@code EcosystemSleepVisualSupport} would
 * fall back to the vanilla {@code setInSittingPose}, which AM's raccoon never reads (it keeps its own SITTING
 * entity data, written by its overridden {@code setOrderedToSit}).
 *
 * <p>The visual itself is client-side and comes from the synced BB asleep state ({@code CacSleepSync} packet ->
 * {@code CacSleepClientCache}), read by the model mixin. This adapter therefore needs no new entity data. It keeps a
 * server-side, non-persisted flag (a raccoon saved mid-nap reloads awake). On sleep start it clears AM's standing
 * and begging flags, so AM's stand / beg poses (and their item-in-paw rendering) do not blend under the sleep pose.
 * It never touches SITTING, so a tamed raccoon's commands are never changed; tamed raccoons never BB-sleep anyway.
 *
 * <p>Shape follows {@code CritterFerretSleepStateMixin}: real superclass {@link TamableAnimal} (the constructor is
 * discarded), {@code @Pseudo}, string target, {@code remap = false}. Only AM-own names are shadowed
 * ({@code setStanding}, {@code setBegging}; javap alexsmobs-1.22.9: both public, unobfuscated). Gated on alexsmobs
 * in {@code BuildingBridgesMixinPlugin}.
 */
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityRaccoon", remap = false)
public abstract class AMRaccoonSleepStateMixin extends TamableAnimal implements EcosystemSleepVisual {

    @Unique
    private boolean bb$sleepVisual;

    protected AMRaccoonSleepStateMixin(EntityType<? extends TamableAnimal> type, Level level) {
        super(type, level);
    }

    @Shadow(remap = false)
    public abstract void setStanding(boolean standing);

    @Shadow(remap = false)
    public abstract void setBegging(boolean begging);

    @Override
    public void bb$setSleepVisual(boolean on) {
        this.bb$sleepVisual = on;
        if (on) {
            this.setStanding(false);
            this.setBegging(false);
        }
    }

    @Override
    public boolean bb$isSleepVisual() {
        return this.bb$sleepVisual;
    }
}
