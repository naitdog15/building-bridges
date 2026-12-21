package com.temog.notminelegacy.buildingbridges.client.layer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.temog.notminelegacy.buildingbridges.client.VariantChestClientCache;
import com.temog.notminelegacy.buildingbridges.compat.chestvariants.CapybaraChestBridge;
import com.temog.notminelegacy.buildingbridges.compat.chestvariants.ChestVariantBridge;
import com.temog.notminelegacy.buildingbridges.config.toggle.ChestVariantsToggle;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;

/**
 * Re-renders the already-posed parent model with a mostly-transparent overlay
 * texture whose only opaque pixels sit on the chest UVs — the vanilla
 * decal-layer technique (iron golem cracks / capybara_uam's own chest layer).
 * Because the exact same model instance and pose stack are used, the overlay's
 * depth values are bit-identical to the base render, so it draws cleanly over
 * the vanilla chest pixels with no z-fighting and no extra geometry.
 *
 * <p>Purely a bridge for external variant-chest mods (Quark / Ascended Quark /
 * Twilight Forest) — OverdueOverhauls' native ender-chest/shulker-box container
 * kinds have their own entirely separate render layer over there, and this class
 * has no knowledge of them (module boundary: Building Bridges and OverdueOverhauls
 * never reference each other's classes).
 *
 * Fallback behaviour: any missing/unknown/unsynced variant key simply returns
 * early, leaving the vanilla chest visual untouched.
 */
public class VariantChestOverlayLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

    public enum Target {
        /** Vanilla donkey/mule (ChestedHorseModel chest bags, 64x64 atlas). */
        DONKEY_MULE,
        /** capybara_uam capybara (CapybaraModel chest cubes, 80x74 atlas). */
        CAPYBARA
    }

    private final Target target;

    public VariantChestOverlayLayer(RenderLayerParent<T, M> parent, Target target) {
        super(parent);
        this.target = target;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, T entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (entity.isInvisible() || !ChestVariantsToggle.onShared()) return;
        String key = VariantChestClientCache.get(entity.getId());
        if (key == null) return;
        ChestVariantBridge.Entry entry = ChestVariantBridge.byKey(key);
        if (entry == null) return;

        ResourceLocation texture;
        if (target == Target.DONKEY_MULE) {
            if (!(entity instanceof AbstractChestedHorse horse) || !horse.hasChest()) return;
            texture = entry.donkeyOverlay();
        } else {
            // Container type / chest count are native synced entity data — reading
            // them live means a stale cache entry can never paint a chest that the
            // server says is gone.
            if (CapybaraChestBridge.getContainerType(entity) != CapybaraChestBridge.CONTAINER_CHEST) return;
            texture = CapybaraChestBridge.getChestCount(entity) > 1
                    ? entry.capybaraDoubleOverlay()
                    : entry.capybaraSingleOverlay();
        }

        VertexConsumer buffer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(texture));
        this.getParentModel().renderToBuffer(poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY,
                1.0f, 1.0f, 1.0f, 1.0f);
    }
}
