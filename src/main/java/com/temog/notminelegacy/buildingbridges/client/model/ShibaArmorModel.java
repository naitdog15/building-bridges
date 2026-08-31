package com.temog.notminelegacy.buildingbridges.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import org.violetmoon.quark.content.mobs.entity.Shiba;

/**
 * Armor model for Quark Shiba dogs. Mirrors the full Quark 1.21.1 ShibaArmorLayer
 * approach: renders head, ears, torso, and all four legs (tongue and tail omitted).
 * All cubes use CubeDeformation(0.2f) so the mesh sits outside the body surface.
 *
 * Baked on demand via {@link #createArmorLayer()}.bakeRoot() so no
 * EntityRenderersEvent registration is needed.
 */
public class ShibaArmorModel extends EntityModel<Shiba> {

    private final ModelPart main;
    private final ModelPart head;
    private final ModelPart rEar;
    private final ModelPart lEar;
    private final ModelPart torso;
    private final ModelPart rFrontLeg;
    private final ModelPart lFrontLeg;
    private final ModelPart rBackLeg;
    private final ModelPart lBackLeg;
    private boolean sleeping;

    public ShibaArmorModel(ModelPart root) {
        main      = root.getChild("main");
        head      = main.getChild("head");
        rEar      = head.getChild("rEar");
        lEar      = head.getChild("lEar");
        torso     = main.getChild("torso");
        rFrontLeg = main.getChild("rFrontLeg");
        lFrontLeg = main.getChild("lFrontLeg");
        rBackLeg  = main.getChild("rBackLeg");
        lBackLeg  = main.getChild("lBackLeg");
    }

    public static LayerDefinition createArmorLayer() {
        CubeDeformation def = new CubeDeformation(0.2f);
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition main = root.addOrReplaceChild("main", CubeListBuilder.create(), PartPose.ZERO);

        // 0.2f inflation (matching Quark 1.21.1) lifts the mesh above the body surface to prevent z-fighting.
        PartDefinition head = main.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(16, 0).addBox(-4.0F, -10.0F, -4.0F, 8.0F, 11.0F, 6.0F, def)
                        .texOffs(44, 0).addBox(-1.5F, -6.0F, -8.0F, 3.0F, 3.0F, 4.0F, def),
                PartPose.offset(0.0F, 15.0F, -5.0F));

        head.addOrReplaceChild("rEar",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-1.0F, 0.0F, -3.0F, 2.0F, 2.0F, 3.0F, def),
                PartPose.offset(3.0F, -12.0F, 2.0F));

        head.addOrReplaceChild("lEar",
                CubeListBuilder.create().mirror().texOffs(0, 0)
                        .addBox(-1.0F, 0.0F, -3.0F, 2.0F, 2.0F, 3.0F, def),
                PartPose.offset(-3.0F, -12.0F, 2.0F));

        main.addOrReplaceChild("torso",
                CubeListBuilder.create().texOffs(36, 10)
                        .addBox(-3.0F, 0.0F, -4.0F, 6.0F, 14.0F, 8.0F, def),
                PartPose.offset(0.0F, 13.0F, -7.0F));

        main.addOrReplaceChild("rFrontLeg",
                CubeListBuilder.create().texOffs(0, 21)
                        .addBox(-2.0F, 0.0F, -1.0F, 3.0F, 8.0F, 3.0F, def),
                PartPose.offset(3.0F, 16.0F, -5.0F));

        main.addOrReplaceChild("lFrontLeg",
                CubeListBuilder.create().mirror().texOffs(0, 21)
                        .addBox(-1.0F, 0.0F, -1.0F, 3.0F, 8.0F, 3.0F, def),
                PartPose.offset(-3.0F, 16.0F, -5.0F));

        main.addOrReplaceChild("rBackLeg",
                CubeListBuilder.create().texOffs(12, 18)
                        .addBox(-2.0F, -1.0F, -2.0F, 3.0F, 10.0F, 4.0F, def),
                PartPose.offset(3.0F, 15.0F, 4.0F));

        main.addOrReplaceChild("lBackLeg",
                CubeListBuilder.create().mirror().texOffs(12, 18)
                        .addBox(-1.0F, -1.0F, -2.0F, 3.0F, 10.0F, 4.0F, def),
                PartPose.offset(-3.0F, 15.0F, 4.0F));

        return LayerDefinition.create(mesh, 80, 48);
    }

    @Override
    public void prepareMobModel(Shiba shiba, float limbSwing, float limbSwingAmount, float partialTickTime) {
        sleeping = shiba.getBlockStateOn().is(BlockTags.BEDS);
        setRA(rFrontLeg, Mth.cos(limbSwing * 0.6662F) * 1.4F * limbSwingAmount, 0, 0);
        setRA(lFrontLeg, Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 1.4F * limbSwingAmount, 0, 0);
        setRA(rBackLeg,  Mth.cos(limbSwing * 0.6662F + (float) Math.PI) * 1.4F * limbSwingAmount, 0, 0);
        setRA(lBackLeg,  Mth.cos(limbSwing * 0.6662F) * 1.4F * limbSwingAmount, 0, 0);
    }

    @Override
    public void setupAnim(Shiba shiba, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        main.setPos(0F, 0F, 0F);
        lBackLeg.setPos(-3.0F, 15.0F, 4.0F);
        rBackLeg.setPos(3.0F, 15.0F, 4.0F);
        setRA(main,  0,       0F, 0F);
        setRA(torso, 1.5708F, 0F, 0F);

        setRA(head, Mth.cos(ageInTicks * 0.6F) * 0.01F, netHeadYaw * 0.017453292F, Mth.sin(ageInTicks * 0.06F) * 0.06F);
        setRA(lEar, 0F, Mth.cos(ageInTicks * 0.08F) * 0.05F - 0.05F, 0F);
        setRA(rEar, 0F, Mth.sin(ageInTicks * 0.07F) * 0.05F + 0.05F, 0F);

        if (shiba.isInSittingPose()) {
            if (sleeping) {
                main.setPos(16F, 18.0F, 0F);
                setRA(main, 0F, 0F, 1.5708F);
                setRA(lBackLeg,  Mth.cos(ageInTicks * 0.2F)  * 0.1F,  0F, Mth.sin(ageInTicks * 0.18F) * 0.12F);
                setRA(rBackLeg,  Mth.sin(ageInTicks * 0.22F) * 0.08F, 0F, Mth.cos(ageInTicks * 0.16F) * 0.11F);
                setRA(rFrontLeg, Mth.cos(ageInTicks * 0.19F) * 0.1F,  0F, Mth.sin(ageInTicks * 0.21F) * 0.12F);
                setRA(lFrontLeg, Mth.sin(ageInTicks * 0.18F) * 0.08F, 0F, Mth.cos(ageInTicks * 0.2F)  * 0.11F);
            } else {
                setRA(torso, 1F, 0F, 0F);
                lBackLeg.setPos(-3.0F, 19.0F, 2.0F);
                rBackLeg.setPos(3.0F,  19.0F, 2.0F);
                setRA(lBackLeg,  -1F, -0.5F, 0F);
                setRA(rBackLeg,  -1F, -0.5F, 0F);
                setRA(lFrontLeg, -0.5F, 0.5F, 0F);
                setRA(rFrontLeg, -0.5F, 0.5F, 0F);
            }
        }
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer,
                               int packedLight, int packedOverlay,
                               float red, float green, float blue, float alpha) {
        poseStack.pushPose();
        if (sleeping) poseStack.translate(0, 0.12, 0);
        main.translateAndRotate(poseStack);

        poseStack.pushPose();
        if (young) poseStack.translate(0.0F, 5.0F / 16F, 0F);
        head.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        poseStack.popPose();

        poseStack.pushPose();
        if (young) {
            poseStack.translate(0.0F, 12.0F / 16F, 0F);
            poseStack.scale(0.5F, 0.5F, 0.5F);
        }
        torso.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        rFrontLeg.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        lFrontLeg.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        rBackLeg.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        lBackLeg.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
        poseStack.popPose();

        poseStack.popPose();
    }

    private void setRA(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
