package com.temog.notminelegacy.buildingbridges.compat.aether;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redesigned Aerobunny model — horizontal stance matching the NAS rabbit skeleton,
 * with a "puffy" oversized torso and an Aether-style cloud piece sitting above the back.
 *
 * <p>Skeleton summary (64×64 atlas):
 * <pre>
 *   root
 *   ├── body  pivot(0, 22, 2) rot(-22.5°)           [horizontal like NAS rabbit]
 *   │   ├── torso  addBox(-4,-4,-4.5, 8,8,9)        [puffy main body, UV(0,0)]
 *   │   ├── cloud  offset(0,-5.5,0)                 [Aether cloud puff above back]
 *   │   │   └── addBox(-5,-2,-4, 10,4,8)            [UV(0,16)]
 *   │   ├── tail   offset(0,-2.5,4)                 [UV(0,40)]
 *   │   ├── head   offset(0,-4.5,-8) rot(+22.5°)    [UV(0,28)]
 *   │   │   ├── right_ear  UV(36,0)
 *   │   │   └── left_ear   UV(44,0)
 *   │   └── frontlegs  offset(0,-1,-7)
 *   │       ├── right_front_leg  UV(36,8)
 *   │       └── left_front_leg   UV(44,8)
 *   └── backlegs  pivot(0,22,2)                     [no rotation — world space]
 *       ├── right_hind_leg  offset(-2.5,0.5,0)
 *       │   └── right_haunch  UV(20,40)
 *       └── left_hind_leg   offset(2.5,0.5,0)
 *           └── left_haunch  UV(38,40)
 * </pre>
 *
 * <p>Animation states are managed per-entity in a static map keyed by entity runtime ID,
 * avoiding any entity-side mixin. Three states: hop (while moving), idle (while still),
 * and air_puff (while puffiness > 0).
 */
@OnlyIn(Dist.CLIENT)
public class BetterAerbunnyModel extends HierarchicalModel<LivingEntity> {

    private static final float DEG = Mth.PI / 180.0F;

    // Per-entity animation states: index 0=hop, 1=idle, 2=air_puff
    private static final Map<Integer, AnimationState[]> ENTITY_STATES = new ConcurrentHashMap<>();

    private static volatile Method buildingbridges$getPuffinessMethod;
    private static volatile Method buildingbridges$getPuffSubtractMethod;

    private final ModelPart root;
    private final ModelPart head;

    private float puffiness;

    public BetterAerbunnyModel(ModelPart root) {
        this.root = root;
        this.head = root.getChild("body").getChild("head");
    }

    /**
     * 64×64 atlas. UV regions:
     *   torso        (8W,8H,9D)  → texOffs(0,0)  → [0-33, 0-16]
     *   cloud        (10W,4H,8D) → texOffs(0,16) → [0-35, 16-27]
     *   head         (5W,5H,5D)  → texOffs(0,28) → [0-19, 28-37]
     *   tail         (3W,3H,3D)  → texOffs(0,40) → [0-11, 40-45]
     *   right_ear    (2W,5H,1D)  → texOffs(36,0) → [36-41, 0-5]
     *   left_ear     (2W,5H,1D)  → texOffs(44,0) → [44-49, 0-5]
     *   right_front_leg (2W,4H,2D) → texOffs(36,8) → [36-43, 8-13]
     *   left_front_leg  (2W,4H,2D) → texOffs(44,8) → [44-51, 8-13]
     *   right_haunch (2W,1H,6D)  → texOffs(20,40) → [20-35, 40-46]
     *   left_haunch  (2W,1H,6D)  → texOffs(38,40) → [38-53, 40-46]
     */
    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Body pivot: matches NAS adult rabbit exactly — (0,23,4) with -22.5° horizontal tilt.
        // The torso HANGS above this pivot (Y goes negative = upward), so the bottom of the
        // torso sits near the body pivot and nothing extends below the feet.
        PartDefinition body = root.addOrReplaceChild("body",
                CubeListBuilder.create(),
                PartPose.offsetAndRotation(0.0F, 23.0F, 4.0F, -0.3927F, 0.0F, 0.0F));

        // Torso: same 8×8×9 dimensions (UV unchanged). Box Y: -8..0, Z: -9..0 so the
        // pivot is at the bottom-back corner and the torso hangs upward/forward.
        body.addOrReplaceChild("torso",
                CubeListBuilder.create().texOffs(0, 0)
                        .addBox(-4.0F, -8.0F, -9.0F, 8.0F, 8.0F, 9.0F),
                PartPose.ZERO);

        // Cloud: Aether puff sitting over the back-top of the torso. Pivot Y=-9 puts the cloud
        // bottom (Y=-7) 1 unit into the torso top (Y=-8) so it reads as merged, not floating.
        body.addOrReplaceChild("cloud",
                CubeListBuilder.create().texOffs(0, 16)
                        .addBox(-5.0F, -2.0F, -4.0F, 10.0F, 4.0F, 8.0F),
                PartPose.offset(0.0F, -9.0F, -2.0F));

        // Tail: tucked against the upper-back of the torso, peeking out just below the cloud.
        body.addOrReplaceChild("tail",
                CubeListBuilder.create().texOffs(0, 40)
                        .addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F),
                PartPose.offset(0.0F, -4.5F, 0.5F));

        // Head: sits ON the front-top of the taller torso. The torso here is 8 tall (top at
        // Y=-8) vs NAS's 6, so the head offset Y is raised 2 units from the NAS value
        // (-5.2929 → -7.2929) to crown the body instead of sinking into it. Box framing copies
        // NAS (front face 4 units ahead of the pivot) so the snout reads as a clear face.
        // Counter-rotation +22.5° cancels the body tilt so the head faces forward.
        PartDefinition head = body.addOrReplaceChild("head",
                CubeListBuilder.create().texOffs(0, 28)
                        .addBox(-2.5F, -3.0F, -4.0F, 5.0F, 5.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, -7.2929F, -8.1213F, 0.3927F, 0.0F, 0.0F));

        // Ears root at the head top-back (NAS relationship to the head). Folded forward-down
        // ~30° (xRot 0.5236) from the rest pose so they droop instead of standing straight up.
        // Same length — this is a rotation, not a resize, so the ear UV is untouched.
        // The HOP/IDLE/AIR_PUFF ear keyframes layer ON TOP of this folded rest pose.
        head.addOrReplaceChild("right_ear",
                CubeListBuilder.create().texOffs(36, 0)
                        .addBox(-1.0F, -4.2929F, -0.1213F, 2.0F, 5.0F, 1.0F),
                PartPose.offsetAndRotation(-1.5F, -3.7071F, -0.8787F, 0.5236F, 0.0F, -0.1047F));

        head.addOrReplaceChild("left_ear",
                CubeListBuilder.create().texOffs(44, 0)
                        .addBox(-1.0F, -4.2929F, -0.1213F, 2.0F, 5.0F, 1.0F),
                PartPose.offsetAndRotation(1.5F, -3.7071F, -0.8787F, 0.5236F, 0.0F, 0.1047F));

        // Frontlegs group: NAS-matched position at the bottom-front of the torso
        PartDefinition frontlegs = body.addOrReplaceChild("frontlegs",
                CubeListBuilder.create(),
                PartPose.offset(0.0F, -1.5349F, -6.3108F));

        frontlegs.addOrReplaceChild("right_front_leg",
                CubeListBuilder.create().texOffs(36, 8)
                        .addBox(-1.0F, -1.0F, -1.0F, 2.0F, 4.0F, 2.0F),
                PartPose.offsetAndRotation(-2.0F, 1.9239F, 0.3827F, 0.3927F, 0.0F, 0.0F));

        frontlegs.addOrReplaceChild("left_front_leg",
                CubeListBuilder.create().texOffs(44, 8)
                        .addBox(-1.0F, -1.0F, -1.0F, 2.0F, 4.0F, 2.0F),
                PartPose.offsetAndRotation(2.0F, 1.9239F, 0.4827F, 0.3927F, 0.0F, 0.0F));

        // Backlegs group: sibling to body at IDENTICAL root offset (0,23,4) — no rotation.
        // Must match body's XZ pivot exactly so haunches align with the body when it moves.
        PartDefinition backlegs = root.addOrReplaceChild("backlegs",
                CubeListBuilder.create(),
                PartPose.offset(0.0F, 23.0F, 4.0F));

        PartDefinition rightHindLeg = backlegs.addOrReplaceChild("right_hind_leg",
                CubeListBuilder.create(),
                PartPose.offset(-3.0F, 0.5F, 0.0F));

        rightHindLeg.addOrReplaceChild("right_haunch",
                CubeListBuilder.create().texOffs(20, 40)
                        .addBox(-1.0F, 0.0F, -5.0F, 2.0F, 1.0F, 6.0F),
                PartPose.offsetAndRotation(0.0F, -0.5F, 0.0F, 0.0F, 0.3927F, 0.0F));

        PartDefinition leftHindLeg = backlegs.addOrReplaceChild("left_hind_leg",
                CubeListBuilder.create(),
                PartPose.offset(3.0F, 0.5F, 0.0F));

        leftHindLeg.addOrReplaceChild("left_haunch",
                CubeListBuilder.create().texOffs(38, 40)
                        .addBox(-1.0F, 0.0F, -5.0F, 2.0F, 1.0F, 6.0F),
                PartPose.offsetAndRotation(0.0F, -0.5F, 0.0F, 0.0F, -0.3927F, 0.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void prepareMobModel(LivingEntity entity, float limbSwing, float limbSwingAmount, float partialTick) {
        super.prepareMobModel(entity, limbSwing, limbSwingAmount, partialTick);
        this.puffiness = buildingbridges$readPuffiness(entity, partialTick);
        AnimationState[] s = entityStates(entity);
        s[0].animateWhen(limbSwingAmount > 0.01F, entity.tickCount);   // hop
        s[1].animateWhen(limbSwingAmount <= 0.01F, entity.tickCount);  // idle
        s[2].animateWhen(this.puffiness > 0.1F, entity.tickCount);     // air puff
    }

    @Override
    public void setupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount,
                          float ageInTicks, float netHeadYaw, float headPitch) {
        this.root().getAllParts().forEach(ModelPart::resetPose);
        AnimationState[] s = entityStates(entity);
        this.animate(s[0], AerbunnyAnimation.HOP,             ageInTicks, 1.0F);
        this.animate(s[1], AerbunnyAnimation.IDLE_HEAD_TILT,  ageInTicks, 1.0F);
        this.animate(s[2], AerbunnyAnimation.AIR_PUFF,        ageInTicks, 1.0F);
        // Layer head look-direction on top of all animations
        this.head.xRot += headPitch  * DEG;
        this.head.yRot += netHeadYaw * DEG;
    }

    @Override
    public void renderToBuffer(PoseStack poseStack, VertexConsumer consumer,
                               int packedLight, int packedOverlay,
                               float r, float g, float b, float a) {
        // The Aether AerbunnyRenderer.scale() does translate(0, 0.2, 0) AFTER the (-1,-1,1)
        // flip, which shoves the model 0.2 blocks (3.2 px) DOWN — built for Aether's original
        // floating model, but it sinks our ground-based NAS skeleton into the floor. Cancel it
        // here with a matching upward lift so the feet sit on the ground in every pose.
        poseStack.pushPose();
        poseStack.translate(0.0D, -0.2D, 0.0D);
        this.root().render(poseStack, consumer, packedLight, packedOverlay, r, g, b, a);
        poseStack.popPose();
    }

    @Override
    public ModelPart root() {
        return this.root;
    }

    // -------------------------------------------------------------------------

    private static AnimationState[] entityStates(LivingEntity entity) {
        return ENTITY_STATES.computeIfAbsent(entity.getId(), id ->
                new AnimationState[]{new AnimationState(), new AnimationState(), new AnimationState()});
    }

    private static float buildingbridges$readPuffiness(LivingEntity entity, float partialTick) {
        try {
            if (buildingbridges$getPuffinessMethod == null) {
                Method m = entity.getClass().getMethod("getPuffiness");
                m.setAccessible(true);
                buildingbridges$getPuffinessMethod = m;
            }
            if (buildingbridges$getPuffSubtractMethod == null) {
                Method m = entity.getClass().getMethod("getPuffSubtract");
                m.setAccessible(true);
                buildingbridges$getPuffSubtractMethod = m;
            }
            int rawPuff     = ((Number) buildingbridges$getPuffinessMethod.invoke(entity)).intValue();
            int rawSubtract = ((Number) buildingbridges$getPuffSubtractMethod.invoke(entity)).intValue();
            return Mth.lerp(partialTick, rawPuff, rawPuff - rawSubtract) / 20.0F;
        } catch (Exception e) {
            return 0.0F;
        }
    }
}
