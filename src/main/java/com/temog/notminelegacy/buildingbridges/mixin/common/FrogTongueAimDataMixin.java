package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IFrogTongueAim;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.animal.frog.Frog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the three synced floats {@link IFrogTongueAim} exposes to vanilla {@code Frog} — same
 * "static accessor field + defineSynchedData TAIL inject" shape as {@code SheepGlowDataMixin}.
 * See {@link IFrogTongueAim} for why this data exists.
 */
@Mixin(Frog.class)
public abstract class FrogTongueAimDataMixin implements IFrogTongueAim {

    @Unique
    private static final EntityDataAccessor<Float> NML_TONGUE_PITCH =
            SynchedEntityData.defineId(Frog.class, EntityDataSerializers.FLOAT);
    @Unique
    private static final EntityDataAccessor<Float> NML_TONGUE_YAW_OFFSET =
            SynchedEntityData.defineId(Frog.class, EntityDataSerializers.FLOAT);
    @Unique
    private static final EntityDataAccessor<Float> NML_TONGUE_DISTANCE =
            SynchedEntityData.defineId(Frog.class, EntityDataSerializers.FLOAT);
    @Unique
    private static final EntityDataAccessor<Float> NML_TONGUE_PROGRESS =
            SynchedEntityData.defineId(Frog.class, EntityDataSerializers.FLOAT);

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void nml$defineTongueAimData(CallbackInfo ci) {
        Frog self = (Frog) (Object) this;
        self.getEntityData().define(NML_TONGUE_PITCH, 0.0F);
        self.getEntityData().define(NML_TONGUE_YAW_OFFSET, 0.0F);
        self.getEntityData().define(NML_TONGUE_DISTANCE, 0.0F);
        self.getEntityData().define(NML_TONGUE_PROGRESS, 0.0F);
    }

    @Override
    public void nml$setTongueAim(float pitchDeg, float yawOffsetDeg, float distance) {
        Frog self = (Frog) (Object) this;
        self.getEntityData().set(NML_TONGUE_PITCH, pitchDeg);
        self.getEntityData().set(NML_TONGUE_YAW_OFFSET, yawOffsetDeg);
        self.getEntityData().set(NML_TONGUE_DISTANCE, distance);
    }

    @Override
    public void nml$setTongueProgress(float progress) {
        ((Frog) (Object) this).getEntityData().set(NML_TONGUE_PROGRESS, progress);
    }

    @Override
    public void nml$clearTongueAim() {
        Frog self = (Frog) (Object) this;
        self.getEntityData().set(NML_TONGUE_DISTANCE, 0.0F);
        self.getEntityData().set(NML_TONGUE_PROGRESS, 0.0F);
    }

    @Override
    public boolean nml$isTongueAimActive() {
        return ((Frog) (Object) this).getEntityData().get(NML_TONGUE_DISTANCE) > 0.0F;
    }

    @Override
    public float nml$getTonguePitchDeg() {
        return ((Frog) (Object) this).getEntityData().get(NML_TONGUE_PITCH);
    }

    @Override
    public float nml$getTongueYawOffsetDeg() {
        return ((Frog) (Object) this).getEntityData().get(NML_TONGUE_YAW_OFFSET);
    }

    @Override
    public float nml$getTongueDistance() {
        return ((Frog) (Object) this).getEntityData().get(NML_TONGUE_DISTANCE);
    }

    @Override
    public float nml$getTongueProgress() {
        return ((Frog) (Object) this).getEntityData().get(NML_TONGUE_PROGRESS);
    }
}
