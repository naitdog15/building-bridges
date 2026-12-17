package com.temog.notminelegacy.buildingbridges.mixin.nuclear.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;
import com.temog.notminelegacy.buildingbridges.mixin.nuclear.NuclearBridgeMixinPlugin;

import net.minecraftforge.client.event.RenderGuiEvent;

/** Enlightend's rad bar and radiation vignettes are hidden; Create Nuclear's radiation HUD is the only one. */
@Pseudo
@Mixin(targets = {
        "net.mcreator.enlightened_end.client.screens.RadiationBarOverlay",
        "net.mcreator.enlightened_end.client.screens.RadiatedOverlayOverlay",
        "net.mcreator.enlightened_end.client.screens.RadiationFatalOverlay"
}, remap = false, priority = NuclearBridgeMixinPlugin.PRIORITY)
public abstract class RadiationOverlayMixin {
    @Inject(method = "eventHandler(Lnet/minecraftforge/client/event/RenderGuiEvent$Pre;)V", at = @At("HEAD"), cancellable = true, remap = false)
    private static void buildingbridges$hide(RenderGuiEvent.Pre event, CallbackInfo ci) {
        if (NuclearBridge.clientActive()) {
            ci.cancel();
        }
    }
}
