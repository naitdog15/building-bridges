package com.temog.notminelegacy.buildingbridges.mixin.common;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives Naturalist bears a gentler cobweb experience: a smaller movement-speed penalty than the
 * vanilla 0.25/0.05 stuck vector, plus (handled bear-side) a chance to break a web they have been
 * stuck in long enough. Guarded by the {@code naturalist} modId in {@link
 * com.temog.notminelegacy.buildingbridges.mixin.BuildingBridgesMixinPlugin}; only acts on entities
 * carrying {@link IBearTameCompanion}, so other entities keep vanilla cobweb behaviour.
 */
@Mixin(WebBlock.class)
public class WebBlockBearMixin {

    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void buildingbridges$bearCobweb(BlockState state, Level level, BlockPos pos,
                                            Entity entity, CallbackInfo ci) {
        if (!(entity instanceof IBearTameCompanion bear)) return;
        if (!bear.buildingbridges$participating()) return; // bridge off for this bear: vanilla cobweb

        // Gentler than vanilla's (0.25, 0.05, 0.25). speedPercent/100 is the horizontal multiplier;
        // vertical is half of that so bears still sink/climb a little slower than they walk.
        double h = Math.max(0.05, BearConfig.BEAR_COBWEB_SPEED_PERCENT.get() / 100.0);
        entity.makeStuckInBlock(state, new Vec3(h, h * 0.5, h));

        // Dwell tracking + chance to break the web (server-side; no-op on the client).
        bear.buildingbridges$tickCobwebContact(level, pos);

        ci.cancel(); // fully replace vanilla cobweb handling for bears
    }
}
