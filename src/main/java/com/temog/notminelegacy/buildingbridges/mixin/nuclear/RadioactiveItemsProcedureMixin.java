package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraftforge.eventbus.api.Event;

/** Carried radioactive items are counted by Create Nuclear's item registry, not Enlightend's inventory scan. */
@Pseudo
@Mixin(targets = "net.mcreator.enlightened_end.procedures.RadioactiveItemsProcedure", remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class RadioactiveItemsProcedureMixin {
    @Inject(method = "execute(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$skip(Event event, LevelAccessor world, Entity entity, CallbackInfo ci) {
        if (NuclearBridge.active()) {
            ci.cancel();
        }
    }
}
