package com.temog.notminelegacy.buildingbridges.mixin.compat;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** These shape builders enumerate geometry and waterlogging, but not The Sift's ichorlogging. */
@Pseudo
@Mixin(targets = {
        "dev.hexnowloading.dungeonnowloading.block.MendingAuraWallBlock",
        "net.mehvahdjukaar.supplementaries.common.block.blocks.WickerFenceBlock"
}, remap = false)
public abstract class IchorloggedWallShapeMixin {
    @Inject(method = "makeShapes", at = @At("RETURN"), cancellable = true, remap = false)
    private void bb$includeIchorloggedStates(float postWidth, float wallWidth, float postHeight,
            float wallBottom, float lowHeight, float tallHeight,
            CallbackInfoReturnable<Map<BlockState, VoxelShape>> cir) {
        Map<BlockState, VoxelShape> original = cir.getReturnValue();
        Map<BlockState, VoxelShape> expanded = new HashMap<>(original);
        original.forEach((state, shape) -> {
            state.getProperties().forEach(property -> {
                if (property instanceof BooleanProperty flag && flag.getName().equals("ichorlogged")) {
                    expanded.put(state.setValue(flag, false), shape);
                    expanded.put(state.setValue(flag, true), shape);
                }
            });
        });
        cir.setReturnValue(expanded);
    }
}
