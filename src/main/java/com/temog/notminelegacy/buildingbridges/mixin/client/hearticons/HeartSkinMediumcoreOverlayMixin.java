package com.temog.notminelegacy.buildingbridges.mixin.client.hearticons;

import com.temog.notminelegacy.buildingbridges.client.MediumcoreHeartSkins;

import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mediumcore's own red hearts stand down when the health bar already drew the faced sheet. */
@Pseudo
@Mixin(targets = "com.github.alexmodguy.mediumcore.client.ClientProxy", remap = false)
public abstract class HeartSkinMediumcoreOverlayMixin {

    @Inject(method = "onPostRenderGuiOverlay", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void buildingbridges$alreadyDrawn(RenderGuiOverlayEvent.Post event, CallbackInfo ci) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.PLAYER_HEALTH.id()) && MediumcoreHeartSkins.consumeBarSkinned()) ci.cancel();
    }
}
