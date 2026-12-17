package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.world.level.LevelAccessor;

/** Depleted irradium shelters against Create Nuclear's radiation instead of draining Enlightend's dose. */
@Pseudo
@Mixin(targets = "net.mcreator.enlightened_end.procedures.DepletedIrradiumUpdateTickProcedure", remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class DepletedIrradiumProcedureMixin {
    @Inject(method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDD)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$absorb(LevelAccessor world, double x, double y, double z, CallbackInfo ci) {
        if (NuclearBridge.active()) {
            NuclearBridge.absorb(world, x, y, z);
            ci.cancel();
        }
    }
}
