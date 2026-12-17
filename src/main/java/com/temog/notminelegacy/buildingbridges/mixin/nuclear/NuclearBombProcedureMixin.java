package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

/** The Nuclear Bomb's explosion no longer writes Enlightend's own dose; its radiation comes from the bridge's burst. */
@Pseudo
@Mixin(targets = "net.mcreator.enlightened_end.procedures.ActivatedNuclearTNTOnEntityTickUpdateProcedure", remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class NuclearBombProcedureMixin {
    @ModifyConstant(method = "execute(Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;)V",
            constant = @Constant(doubleValue = 20000.0D), remap = false)
    private static double buildingbridges$noNativeDose(double rads) {
        return NuclearBridge.active() ? 0.0D : rads;
    }
}
