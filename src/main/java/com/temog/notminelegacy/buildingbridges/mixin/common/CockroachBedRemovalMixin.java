package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBedHide;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature 1 (bed hiding) destroy eject — plan §1/§4.1. Targets vanilla {@code BlockBehaviour} so
 * the {@code onRemove} HEAD hook still fires while the BlockEntity exists, across every removal
 * path (player/creative break, the partner half collapsing via {@code updateShape}, explosions,
 * {@code /setblock}, pistons) — wider than containers' {@code BreakEvent}-only path (D13). Vanilla
 * target, default remap (refmap), per the plan's mixin-naming convention.
 */
@Mixin(BlockBehaviour.class)
public abstract class CockroachBedRemovalMixin {

    /**
     * Guard: only a {@link BedBlock} instance, only server side, and only a genuine removal — an
     * {@code OCCUPIED} toggle (sleep start/stop) calls {@code onRemove} with the SAME block
     * (different {@code OCCUPIED} value only), so {@code state.is(newState.getBlock())} being true
     * there correctly skips it. {@code (Object) this} is the concrete {@code Block} instance this
     * mixin is woven into (every {@code Block} extends {@code BlockBehaviour}).
     */
    @Inject(method = "onRemove", at = @At("HEAD"))
    private void buildingbridges$onBedRemoved(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving, CallbackInfo ci) {
        if ((Object) this instanceof BedBlock
                && !level.isClientSide
                && !state.is(newState.getBlock())
                && level instanceof ServerLevel serverLevel) {
            CockroachBedHide.onBedRemoved(serverLevel, pos, state);
        }
    }
}
