package com.temog.notminelegacy.buildingbridges.mixin.client.hearticons;

import com.temog.notminelegacy.buildingbridges.client.MediumcoreHeartSkins;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The Dunes desiccated hearts: draws from the Mediumcore-faced sheet. */
@Pseudo
@Mixin(targets = "com.temog.thedunes.client.DesiccatedClient", remap = false)
public abstract class HeartSkinDunesMixin {

    @ModifyArg(method = "onHealthPre", remap = false, require = 0, index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIFFIIII)V", remap = true))
    private static ResourceLocation buildingbridges$mediumcoreSheet(ResourceLocation sheet) {
        return MediumcoreHeartSkins.swap(sheet);
    }

    /** Containers and absorption hearts come from the vanilla sheet through a second blit overload. */
    @ModifyArg(method = "onHealthPre", remap = false, require = 0, index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIFFIIII)V", remap = true))
    private static ResourceLocation buildingbridges$mediumcoreIcons(ResourceLocation sheet) {
        return MediumcoreHeartSkins.swap(sheet);
    }
}
