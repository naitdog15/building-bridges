package com.temog.notminelegacy.buildingbridges.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

public final class JarredNaturalistFireflyModel {
    private final ModelPart root;
    private final ModelPart leftWing;
    private final ModelPart rightWing;

    public JarredNaturalistFireflyModel(ModelPart root) {
        this.root = root;
        this.leftWing = root.getChild("left_wing");
        this.rightWing = root.getChild("right_wing");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild("body",
                CubeListBuilder.create()
                        .texOffs(0, 6).addBox(-3.0F, -2.5F, -2.0F, 6.0F, 5.0F, 6.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("head",
                CubeListBuilder.create()
                        .texOffs(0, 17).addBox(-2.0F, -2.0F, -3.0F, 4.0F, 4.0F, 3.0F),
                PartPose.offset(0.0F, -0.5F, -2.0F));
        root.addOrReplaceChild("antennae",
                CubeListBuilder.create()
                        .texOffs(14, 17).addBox(-2.0F, -1.0F, -3.0F, 4.0F, 2.0F, 3.0F),
                PartPose.offset(0.0F, -2.7F, -4.3F));
        root.addOrReplaceChild("left_wing",
                CubeListBuilder.create()
                        .texOffs(0, 0).mirror().addBox(0.0F, 0.0F, -1.0F, 9.0F, 0.0F, 6.0F).mirror(false),
                PartPose.offset(1.5F, -3.0F, 0.0F));
        root.addOrReplaceChild("right_wing",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-9.0F, 0.0F, -1.0F, 9.0F, 0.0F, 6.0F),
                PartPose.offset(-1.5F, -3.0F, 0.0F));

        return LayerDefinition.create(mesh, 32, 32);
    }

    public void setupAnim(float ageInTicks) {
        this.leftWing.resetPose();
        this.rightWing.resetPose();

        float flap = (float) Math.sin(ageInTicks * 1.35F) * 0.85F;
        this.leftWing.zRot = 0.2F + flap;
        this.rightWing.zRot = -0.2F - flap;
        this.leftWing.yRot = -0.28F;
        this.rightWing.yRot = 0.28F;
    }

    public void renderToBuffer(PoseStack poseStack, VertexConsumer consumer, int packedLight,
                               int packedOverlay, float red, float green, float blue, float alpha) {
        this.root.render(poseStack, consumer, packedLight, packedOverlay, red, green, blue, alpha);
    }
}
