package com.temog.notminelegacy.buildingbridges.mixin.client.hearticons;

import com.temog.notminelegacy.buildingbridges.client.MediumcoreHeartSkins;

import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Vanilla heart states: draws from the Mediumcore-faced sheet. */
@Mixin(net.minecraft.client.gui.Gui.class)
public abstract class HeartSkinVanillaMixin {

    @ModifyArg(method = "renderHeart", require = 0, index = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V", remap = true))
    private ResourceLocation buildingbridges$mediumcoreSheet(ResourceLocation sheet) {
        return MediumcoreHeartSkins.swapBar(sheet);
    }
}
