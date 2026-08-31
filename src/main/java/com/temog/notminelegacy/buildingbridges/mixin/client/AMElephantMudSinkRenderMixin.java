package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityElephant;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sinks AM's elephant model into the ground while {@code BB_STUCK_IN_MUD} is set (most of the
 * hitbox resting on mud this tick — see {@code AMElephantBridgeMixin}) and eases it back out once
 * it steps off, so the ground visually gives way under its footprint. Wraps the ENTIRE
 * render call in one outer {@link PoseStack} translate (HEAD push/translate, RETURN pop) —
 * everything rendered inside this call (base model, tusk scale, mud/sleep/chest overlay
 * layers) sinks together as one silhouette, the same push/pop-around-render technique
 * {@code AerbunnyModelSwapMixin} uses to swap models.
 *
 * <p>Purely a render-time offset: the entity's actual position and collision box are
 * untouched. {@code AMElephantBridgeMixin#bb$clampMudVelocity()} is what actually resists
 * movement — this mixin only makes that resistance visually legible.
 *
 * <p>Guarded by the alexsmobs mod-ID check in {@code BuildingBridgesMixinPlugin}.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class AMElephantMudSinkRenderMixin {

    /** entity id → {current eased progress 0..1, last render clock (ageInTicks)}. */
    @Unique
    private static final Map<Integer, float[]> buildingbridges$sinkState = new ConcurrentHashMap<>();

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD")
    )
    private void buildingbridges$pushMudSink(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (!(entity instanceof EntityElephant elephant)) return;
        boolean stuck = ((IElephantBridge) elephant).buildingbridges$isStuckInMud();

        float ageInTicks = entity.tickCount + partialTick;
        int id = entity.getId();
        float[] state = buildingbridges$sinkState.computeIfAbsent(id, i -> new float[]{0.0F, ageInTicks});
        // ageInTicks is a per-entity clock (mirrors ElephantMudOverlayLayer's fade timing) —
        // frame-rate independent and multi-pass safe: a repeat render this frame sees elapsed 0.
        float elapsed = Math.max(0.0F, ageInTicks - state[1]);
        state[1] = ageInTicks;
        float step = elapsed / IElephantBridge.MUD_SINK_EASE_TICKS;
        state[0] = stuck ? Math.min(1.0F, state[0] + step) : Math.max(0.0F, state[0] - step);
        float progress = state[0];
        if (progress <= 0.0F) {
            // Only forget the entry once it's actually eased back OUT (not stuck). The entry's
            // state[1] is seeded to this call's own ageInTicks at creation, so elapsed — and
            // therefore progress — is unavoidably 0 on the very first call for a newly-stuck
            // elephant. Removing unconditionally here would purge that brand-new entry before
            // any real time elapsed against it, so the next frame just recreates it and progress
            // could never climb off 0. Keeping it alive while still stuck lets the NEXT frame
            // compute a real (nonzero) elapsed against the previous frame's clock.
            if (!stuck) buildingbridges$sinkState.remove(id);
        }

        poseStack.pushPose();
        if (progress > 0.0F) {
            poseStack.translate(0.0, -(progress * IElephantBridge.MUD_SINK_MAX_OFFSET), 0.0);
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN")
    )
    private void buildingbridges$popMudSink(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (!(entity instanceof EntityElephant)) return;
        poseStack.popPose();
    }
}
