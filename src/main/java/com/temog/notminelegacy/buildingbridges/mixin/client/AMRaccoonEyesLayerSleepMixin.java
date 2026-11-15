package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepEyesLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave B2: hides AM's glowing raccoon eyes ({@code LayerRaccoonEyes}, {@code RenderType.eyes}, drawn in the dark)
 * while the raccoon is BB-asleep with closed eyes ({@link AmSleepEyesLayer#eyesClosed}), the same rule AM's own
 * {@code LayerTigerEyes} applies to a sleeping tiger. Otherwise the glow would shine through the closed lids at
 * dusk or inside a dark den. HEAD cancel of the typed {@code render(.., EntityRaccoon, ..)}, which keeps its readable
 * name in the shipped jar (javap alexsmobs-1.22.9: only the erased bridge is {@code m_6494_}). {@code @Pseudo},
 * string target, {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.layer.LayerRaccoonEyes", remap = false)
public abstract class AMRaccoonEyesLayerSleepMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/alexsmobs/entity/EntityRaccoon;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$noGlowWhileAsleep(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                      EntityRaccoon raccoon, float limbSwing, float limbSwingAmount, float partialTicks,
                                      float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (AmSleepEyesLayer.eyesClosed(raccoon)) {
            ci.cancel();
        }
    }
}
