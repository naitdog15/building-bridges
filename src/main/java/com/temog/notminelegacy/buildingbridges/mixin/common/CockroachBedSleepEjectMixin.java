package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBedHide;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature 1 (bed hiding) sleep eject — plan §1/§4.1. Targets vanilla {@code LivingEntity} (covers
 * players, villagers, anything that can sleep) rather than any one sleeper subclass — ratified: any
 * sleeping {@code LivingEntity} triggers the eject, not just players. Vanilla target, default remap
 * (refmap), per the plan's mixin-naming convention.
 */
@Mixin(LivingEntity.class)
public abstract class CockroachBedSleepEjectMixin {

    /** {@code startSleeping} always runs on whichever side called it, but the client side has no
     *  bed-reserve NBT to act on (it never even has the BlockEntity's persistent data) — skip it
     *  the same way {@code CockroachBedHide.onBedRemoved}'s callers already gate on {@code
     *  ServerLevel} rather than duplicating an {@code isClientSide} check here. */
    @Inject(method = "startSleeping", at = @At("TAIL"))
    private void buildingbridges$onStartSleeping(BlockPos pos, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level() instanceof ServerLevel serverLevel) {
            CockroachBedHide.onSleepStart(serverLevel, pos, self);
        }
    }
}
