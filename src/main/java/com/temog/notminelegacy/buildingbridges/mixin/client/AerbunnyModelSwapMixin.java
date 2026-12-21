package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.client.BuildingBridgesClientEvents;
import com.temog.notminelegacy.buildingbridges.compat.aether.BetterAerbunnyModel;
import com.temog.notminelegacy.buildingbridges.config.toggle.AerbunnyOverhaulToggle;
import com.temog.notminelegacy.noaddedsugar.config.NoAddedSugarConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Swaps BetterAerbunnyModel in for every Aerbunny render call, restoring the original
 * Aether model afterwards. Guarded by the aether mod-ID check in BuildingBridgesMixinPlugin.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class AerbunnyModelSwapMixin {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation AERBUNNY_KEY = new ResourceLocation("aether", "aerbunny");

    @Unique
    private static volatile BetterAerbunnyModel buildingbridges$aerbunnyModel;

    @Unique
    private static final ThreadLocal<Deque<EntityModel<?>>> buildingbridges$aerbunnyModelStack =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD")
    )
    private void buildingbridges$swapAerbunnyModel(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (!NoAddedSugarConfig.AERBUNNY_ENHANCEMENTS_ENABLED.get()) return;
        // Babies are handled by AerbunnyBabyModelSwapMixin in NAS (priority 400, fires first).
        if (entity.isBaby()) return;
        if (!buildingbridges$isAerbunny(entity)) return;
        if (!AerbunnyOverhaulToggle.onShared()) return;
        BetterAerbunnyModel model = buildingbridges$resolveModel();
        if (model == null) return;

        @SuppressWarnings({"unchecked", "rawtypes"})
        LivingEntityRenderer self = (LivingEntityRenderer) (Object) this;
        buildingbridges$aerbunnyModelStack.get().push(self.model);
        self.model = model;
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN")
    )
    private void buildingbridges$restoreAerbunnyModel(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (entity.isBaby()) return;
        if (!buildingbridges$isAerbunny(entity)) return;
        Deque<EntityModel<?>> stack = buildingbridges$aerbunnyModelStack.get();
        if (stack.isEmpty()) return;

        @SuppressWarnings({"unchecked", "rawtypes"})
        LivingEntityRenderer self = (LivingEntityRenderer) (Object) this;
        self.model = stack.pop();
    }

    @Unique
    private static boolean buildingbridges$isAerbunny(LivingEntity entity) {
        return AERBUNNY_KEY.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }

    @Unique
    private static volatile boolean buildingbridges$resolveFailed = false;

    @Unique
    private static BetterAerbunnyModel buildingbridges$resolveModel() {
        if (buildingbridges$resolveFailed) return null;
        if (buildingbridges$aerbunnyModel == null) {
            try {
                ModelPart root = Minecraft.getInstance().getEntityModels()
                        .bakeLayer(BuildingBridgesClientEvents.BETTER_AERBUNNY);
                buildingbridges$aerbunnyModel = new BetterAerbunnyModel(root);
                LOGGER.info("[BuildingBridges] BetterAerbunnyModel baked successfully");
            } catch (Exception e) {
                LOGGER.error("[BuildingBridges] Failed to bake BetterAerbunnyModel layer", e);
                buildingbridges$resolveFailed = true;
                return null;
            }
        }
        return buildingbridges$aerbunnyModel;
    }
}
