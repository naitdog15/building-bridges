package com.temog.notminelegacy.buildingbridges.client.layer;

import com.blackgear.vanillabackport.common.level.entities.mob.animal.wolf.ModCrackiness;
import com.blackgear.vanillabackport.common.level.items.WolfArmorItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.temog.notminelegacy.buildingbridges.ShibaWolfArmorData;
import com.temog.notminelegacy.buildingbridges.client.model.ShibaArmorModel;
import org.violetmoon.quark.content.mobs.client.model.ShibaModel;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.Map;

/**
 * Renders VanillaBackport wolf armor on a Quark Shiba dog.
 *
 * Crackiness is expressed by swapping the main texture rather than rendering
 * a second translucent overlay pass. The cracked textures are copies of the
 * base armor texture with crack marks composited in, so cracks are naturally
 * constrained to wherever the armor paint is non-transparent.
 */
public class ShibaArmorLayer extends RenderLayer<Shiba, ShibaModel> {

    private static final ResourceLocation SHIBA_WOLF_ARMOR =
            new ResourceLocation("buildingbridges", "textures/entity/shiba/shiba_wolf_armor.png");

    private static final Map<ModCrackiness.Level, ResourceLocation> CRACKED_TEXTURES = Map.of(
            ModCrackiness.Level.LOW,    new ResourceLocation("buildingbridges", "textures/entity/shiba/shiba_wolf_armor_crackiness_low.png"),
            ModCrackiness.Level.MEDIUM, new ResourceLocation("buildingbridges", "textures/entity/shiba/shiba_wolf_armor_crackiness_medium.png"),
            ModCrackiness.Level.HIGH,   new ResourceLocation("buildingbridges", "textures/entity/shiba/shiba_wolf_armor_crackiness_high.png")
    );

    private final ShibaArmorModel armorModel;

    public ShibaArmorLayer(RenderLayerParent<Shiba, ShibaModel> parent) {
        super(parent);
        this.armorModel = new ShibaArmorModel(ShibaArmorModel.createArmorLayer().bakeRoot());
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight,
                       Shiba shiba, float limbSwing, float limbSwingAmount,
                       float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        ItemStack armorStack = shiba.getItemBySlot(EquipmentSlot.CHEST);
        if (!(armorStack.getItem() instanceof WolfArmorItem)) return;

        // Pick the right texture variant based on synced crack level
        ResourceLocation texture = SHIBA_WOLF_ARMOR;
        if (shiba instanceof ShibaWolfArmorData armorData) {
            int crackOrdinal = armorData.buildingbridges$getWolfArmorCrack();
            if (crackOrdinal > 0) {
                ResourceLocation cracked = CRACKED_TEXTURES.get(ModCrackiness.Level.values()[crackOrdinal]);
                if (cracked != null) texture = cracked;
            }
        }

        // Sync the armor model's animation to match the live Shiba pose
        this.getParentModel().copyPropertiesTo(armorModel);
        armorModel.prepareMobModel(shiba, limbSwing, limbSwingAmount, partialTick);
        armorModel.setupAnim(shiba, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);

        poseStack.pushPose();
        armorModel.renderToBuffer(poseStack,
                buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                packedLight, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        poseStack.popPose();
    }
}
