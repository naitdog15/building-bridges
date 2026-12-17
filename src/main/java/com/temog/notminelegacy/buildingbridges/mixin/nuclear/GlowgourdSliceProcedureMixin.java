package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.world.entity.Entity;

/** Glowgourd Slice gives a short Create Nuclear radiation dose. */
@Pseudo
@Mixin(targets = "net.mcreator.enlightened_end.procedures.GlowgourdSlicePlayerFinishesUsingItemProcedure", remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class GlowgourdSliceProcedureMixin {
    @Inject(method = "execute(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$dose(Entity entity, CallbackInfo ci) {
        if (NuclearBridge.active()) {
            NuclearBridge.glowgourd(entity);
            ci.cancel();
        }
    }
}
