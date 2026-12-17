package com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SpikeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Endergetic replaces each spike's bedrock cap with its crystal holder; this puts the bedrock back. */
@Mixin(value = SpikeFeature.class, priority = 1500)
public abstract class SpikeFeatureCapMixin {
    @Inject(method = "placeSpike", at = @At("TAIL"))
    private void buildingbridges$restoreBedrockCap(ServerLevelAccessor level, RandomSource random,
            SpikeConfiguration config, SpikeFeature.EndSpike spike, CallbackInfo ci) {
        if (EndDragonFightConfig.vanillaArena()) {
            level.setBlock(new BlockPos(spike.getCenterX(), spike.getHeight(), spike.getCenterZ()),
                    Blocks.BEDROCK.defaultBlockState(), 3);
        }
    }
}
