package com.temog.notminelegacy.buildingbridges.mixin.client.hearticons;

import com.temog.notminelegacy.buildingbridges.client.MediumcoreHeartSkins;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Aether life shard hearts: draws from the Mediumcore-faced sheet. */
@Pseudo
@Mixin(targets = "com.aetherteam.aether.client.renderer.AetherOverlays", remap = false)
public abstract class HeartSkinAetherMixin {

    @ModifyArg(method = "renderHearts", remap = false, require = 0, index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V", remap = true))
    private static ResourceLocation buildingbridges$mediumcoreSheet(ResourceLocation sheet) {
        return MediumcoreHeartSkins.swap(sheet);
    }
}
