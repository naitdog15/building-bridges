package com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets Ender Fire stay lit on End bedrock without adding bedrock to Endergetic's block tag, which
 * would turn fire purple on bedrock in every dimension. Both method names are listed because the
 * jar is remapped in the dev environment.
 */
@Pseudo
@Mixin(targets = "com.teamabnormals.endergetic.common.block.EnderFireBlock", remap = false)
public abstract class EnderFireSurvivalMixin {
    @Inject(method = {"canSurvive", "m_7898_"}, at = @At("HEAD"), cancellable = true, remap = false,
            require = 1)
    private void buildingbridges$surviveOnEndBedrock(BlockState state, LevelReader reader, BlockPos pos,
            CallbackInfoReturnable<Boolean> cir) {
        if (reader instanceof Level level && level.dimension() == Level.END
                && level.getBlockState(pos.below()).is(Blocks.BEDROCK)
                && EndDragonFightConfig.trueEnding()
                && EndDragonFightConfig.trueEndingPresent(level)) {
            cir.setReturnValue(true);
        }
    }
}
