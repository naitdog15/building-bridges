package com.temog.notminelegacy.buildingbridges.mixin.endbridge.endergetic;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * With the True Ending fight, fire on bedrock in the End (under the crystals, around the fountain)
 * is Endergetic's purple Ender Fire. Other dimensions are left alone.
 */
@Mixin(BaseFireBlock.class)
public abstract class EnderFirePlacementMixin {
    @Inject(method = "getState(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true)
    private static void buildingbridges$enderFireOnEndBedrock(BlockGetter getter, BlockPos pos,
            CallbackInfoReturnable<BlockState> cir) {
        if (getter instanceof Level level && level.dimension() == Level.END
                && level.getBlockState(pos.below()).is(Blocks.BEDROCK)
                && EndDragonFightConfig.trueEndingPresent(level)) {
            if (EndDragonFightConfig.trueEnding()) {
                Block enderFire = ForgeRegistries.BLOCKS.getValue(new ResourceLocation("endergetic", "ender_fire"));
                if (enderFire != null && enderFire != Blocks.AIR) {
                    cir.setReturnValue(enderFire.defaultBlockState());
                    return;
                }
            }
            // True Ending's soul_fire_base_blocks tag would make this blue soul fire; keep ordinary fire.
            cir.setReturnValue(Blocks.FIRE.defaultBlockState());
        }
    }
}
