package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityBlueJay;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.BlueJayGeoRenderer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels AM's vanilla Citadel render for {@code EntityBlueJay} and delegates to
 * {@link BlueJayGeoRenderer} (Naturalist's GeckoLib bird model) instead.
 *
 * <p>Targets {@code LivingEntityRenderer} generically, not AM's {@code RenderBlueJay} directly —
 * {@code RenderBlueJay} only overrides {@code scale()}/{@code getTextureLocation()}; it inherits
 * {@code render(...)} from {@code LivingEntityRenderer} rather than declaring it itself, and
 * {@code @Inject} into a method a class doesn't declare fails at runtime (see
 * {@code AerbunnyModelSwapMixin} for the identical situation/technique — same class target, same
 * method descriptor, entity-type check up front).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class AMBlueJayRendererMixin {

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"), cancellable = true
    )
    private void buildingbridges$renderBlueJayGeo(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (!(entity instanceof EntityBlueJay jay)) return;
        BlueJayGeoRenderer.renderBlueJay(jay, entityYaw, partialTick, poseStack, buffer, packedLight);
        ci.cancel();
    }
}
