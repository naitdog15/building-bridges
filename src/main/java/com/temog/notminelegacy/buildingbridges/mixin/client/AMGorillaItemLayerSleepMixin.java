package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityGorilla;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepPoses;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 2: hides the held item of AM's {@code LayerGorillaItem} while the gorilla is BB-asleep in its sleep pose (the B2-1
 * rule). The same layer also draws the "Harambe" name-tag halo over the head; the cancel only happens while the
 * hand is not empty, so the halo keeps following the lowered head. In practice a gorilla holding something is
 * eating and never falls asleep (species busy), so this is a safety net for an item picked up mid-nap.
 * Awake mobs, and sleepers with the pose (or closed eyes) switched off, render exactly as before; the item or
 * effect comes back on the frame the wake packet arrives.
 *
 * <p>HEAD cancel of the typed {@code render(.., EntityGorilla, ..)}, which keeps its readable name in the shipped jar
 * (javap alexsmobs-1.22.9: only the erased bridge is {@code m_6494_}). {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.layer.LayerGorillaItem", remap = false)
public abstract class AMGorillaItemLayerSleepMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/alexsmobs/entity/EntityGorilla;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$hideWhileAsleep(PoseStack poseStack, MultiBufferSource buffer, int packedLight, EntityGorilla mob,
                                    float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                                    float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!mob.getMainHandItem().isEmpty() && AmSleepPoses.poseShown(mob, AmSleepPoses.Sleeper.GORILLA)) {
            ci.cancel();
        }
    }
}
