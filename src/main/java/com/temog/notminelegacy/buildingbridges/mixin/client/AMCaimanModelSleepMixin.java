package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityCaiman;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepPoses;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave 3b/3c sleep pose of the AM caiman (flat prone, legs sprawled, jaw closed on the ground, tail curved) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips).
 * TAIL of the typed {@code setupAnim(EntityCaiman, FFFFF)}, after AM's own posing (AM resets to the default pose at the
 * start of every {@code setupAnim}): every bone of the {@link AmSleepPoses#CAIMAN} table is blended towards its sleep
 * value by the eased progress. Same pattern as the wave-3a model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3bc/java-am/tools/am_sleep_fk_w3bc.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelCaiman", remap = false)
public abstract class AMCaimanModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox leftLeg;
    @Shadow(remap = false) @Final private AdvancedModelBox rightLeg;
    @Shadow(remap = false) @Final private AdvancedModelBox leftFoot;
    @Shadow(remap = false) @Final private AdvancedModelBox rightFoot;
    @Shadow(remap = false) @Final private AdvancedModelBox leftArm;
    @Shadow(remap = false) @Final private AdvancedModelBox rightArm;
    @Shadow(remap = false) @Final private AdvancedModelBox leftHand;
    @Shadow(remap = false) @Final private AdvancedModelBox rightHand;
    @Shadow(remap = false) @Final private AdvancedModelBox tail1;
    @Shadow(remap = false) @Final private AdvancedModelBox tail2;
    @Shadow(remap = false) @Final private AdvancedModelBox tail3;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox bottomJaw;
    @Shadow(remap = false) @Final private AdvancedModelBox topJaw;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityCaiman;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityCaiman mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.CAIMAN);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.CAIMAN;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(leftLeg, pose, "leftLeg", p);
        AmSleepPoses.apply(rightLeg, pose, "rightLeg", p);
        AmSleepPoses.apply(leftFoot, pose, "leftFoot", p);
        AmSleepPoses.apply(rightFoot, pose, "rightFoot", p);
        AmSleepPoses.apply(leftArm, pose, "leftArm", p);
        AmSleepPoses.apply(rightArm, pose, "rightArm", p);
        AmSleepPoses.apply(leftHand, pose, "leftHand", p);
        AmSleepPoses.apply(rightHand, pose, "rightHand", p);
        AmSleepPoses.apply(tail1, pose, "tail1", p);
        AmSleepPoses.apply(tail2, pose, "tail2", p);
        AmSleepPoses.apply(tail3, pose, "tail3", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(bottomJaw, pose, "bottomJaw", p);
        AmSleepPoses.apply(topJaw, pose, "topJaw", p);
    }
}
