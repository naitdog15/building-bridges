package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Creative players are immune to radiation, as they were to Enlightend's own. Create Nuclear's gate
 * ({@code canBeIrradiated}) is what its radiation tick, its effect and its spread between mobs all ask, so one
 * answer here covers carried items, biomes and contagion alike. Off with the config switch
 * {@code creativeImmune = false}.
 */
@Pseudo
@Mixin(targets = "net.nuclearteam.createnuclear.content.radiation.capability.RadiationCapability", remap = false,
        priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class RadiationCapabilityMixin {
    @Inject(method = "canBeIrradiated(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"),
            cancellable = true, remap = false)
    private static void buildingbridges$creativeImmune(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player && player.isCreative() && NuclearBridge.creativeImmune()) {
            cir.setReturnValue(false);
        }
    }
}
