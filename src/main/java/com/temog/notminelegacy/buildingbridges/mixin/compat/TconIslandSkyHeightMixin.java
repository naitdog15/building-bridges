package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands.AetherIslandHeight;
import com.temog.notminelegacy.buildingbridges.compat.tconstruct.islands.IslandHeightHook;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Tinkers' SKY island placement (IslandPlacement$1). Replaces the returned Y with an open-sky band, in the Aether only.
 * Applied only when Tinkers' Construct and the Aether are both loaded (see BuildingBridgesMixinPlugin).
 */
@Mixin(targets = "slimeknights.tconstruct.world.worldgen.islands.IslandPlacement$1", remap = false)
public abstract class TconIslandSkyHeightMixin implements IslandHeightHook {
    @Inject(method = "getHeight", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void bb$aetherSkyHeight(ChunkPos pos, ChunkGenerator generator, LevelHeightAccessor level, Rotation rotation,
                                    RandomSource random, RandomState state, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(AetherIslandHeight.adjust(generator, random, cir.getReturnValue()));
    }
}
