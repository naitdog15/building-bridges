package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityAnteater;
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
 * Wave 3a: hides AM's {@code LayerAnteaterTongueItem} (the insect item or leafcutter ant held on the tongue tip) while the
 * anteater is BB-asleep in its sleep pose (the B2-1 rule). An anteater with an ant on its tongue or an item in its paw
 * never falls asleep (species busy), so this is a safety net for the frames around a wake. The baby-on-back layer is
 * untouched (a mother carrying a baby is a vehicle and never sleeps).
 *
 * <p>HEAD cancel of the typed {@code render(.., EntityAnteater, ..)}, which keeps its readable name in the shipped jar
 * (javap alexsmobs-1.22.9: only the erased bridge is {@code m_6494_}). {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.render.layer.LayerAnteaterTongueItem", remap = false)
public abstract class AMAnteaterTongueItemLayerSleepMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILcom/github/alexthe666/alexsmobs/entity/EntityAnteater;FFFFFF)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void bb$hideWhileAsleep(PoseStack poseStack, MultiBufferSource buffer, int packedLight, EntityAnteater mob,
                                    float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
                                    float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (AmSleepPoses.poseShown(mob, AmSleepPoses.Sleeper.ANTEATER)) {
            ci.cancel();
        }
    }
}
