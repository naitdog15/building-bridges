package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepClientCache;
import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave B2 play-test fix B2-1: hides AM's held-item layer ({@code LayerRaccoonItem}) while the raccoon is BB-asleep in
 * its sleep pose. A raccoon carrying non-food loot (a book or tool from {@code AIStealFromVillagers}) may sleep (only
 * food blocks sleep), and AM draws that item at the head transform. On the tucked head it showed as a flat plank
 * across the chin and tail, sticking out about 0.4 blocks.
 *
 * <p>The condition is the synced BB asleep state ({@link CacSleepClientCache}) while the raccoon pose is shown
 * ({@code animEnabled}, {@code amPoseEnabled} and {@code raccoonPose}). The item comes back on the frame the wake
 * packet arrives. An awake raccoon, and one asleep with the pose switched off (its head is then in the awake place),
 * renders the item exactly as before. The item stays in the raccoon's hand; only its drawing is skipped.
 *
 * <p>HEAD cancel of the typed {@code render(.., EntityRaccoon, ..)}, which keeps its readable name in the shipped jar
 * (javap alexsmobs-1.22.9: only the erased bridge is {@code m_6494_}). {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.layer.LayerRaccoonItem", remap = false)
public abstract class AMRaccoonItemLayerSleepMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/alexsmobs/entity/EntityRaccoon;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$noItemWhileAsleep(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                      EntityRaccoon raccoon, float limbSwing, float limbSwingAmount, float partialTicks,
                                      float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (CacSleepClientCache.isAsleep(raccoon) && AmNatSleepClientConfig.animEnabled()
                && AmNatSleepClientConfig.amPoseEnabled() && AmNatSleepClientConfig.raccoonPose()) {
            ci.cancel();
        }
    }
}
