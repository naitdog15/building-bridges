package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.world.level.LevelAccessor;

/** Placed irradium and the fuelled Nuclear Furnace feed Create Nuclear's radiation instead of Enlightend's dose. */
@Pseudo
@Mixin(targets = "net.mcreator.enlightened_end.procedures.RadiationEmissionProcedure", remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class RadiationEmissionProcedureMixin {
    @Inject(method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDD)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$emit(LevelAccessor world, double x, double y, double z, CallbackInfo ci) {
        if (NuclearBridge.active()) {
            NuclearBridge.emitFromBlock(world, x, y, z);
            ci.cancel();
        }
    }
}
