package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntitySugarGlider;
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
 * Wave 2 sleep pose of the AM sugar glider (flat and tucked) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of the
 * typed {@code setupAnim(EntitySugarGlider, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#SUGAR_GLIDER} table is blended towards its sleep value by the
 * eased progress. Same pattern as the B2 {@code AMRaccoonModelSleepMixin}; see {@link AmSleepPoses} for the rule, and
 * wave-2/tools/am_sleep_fk_w2.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelSugarGlider", remap = false)
public abstract class AMSugarGliderModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox leftArm;
    @Shadow(remap = false) @Final private AdvancedModelBox rightArm;
    @Shadow(remap = false) @Final private AdvancedModelBox leftLeg;
    @Shadow(remap = false) @Final private AdvancedModelBox rightLeg;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox leftEar;
    @Shadow(remap = false) @Final private AdvancedModelBox rightEar;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntitySugarGlider;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntitySugarGlider mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.SUGAR_GLIDER);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.SUGAR_GLIDER;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(leftArm, pose, "leftArm", p);
        AmSleepPoses.apply(rightArm, pose, "rightArm", p);
        AmSleepPoses.apply(leftLeg, pose, "leftLeg", p);
        AmSleepPoses.apply(rightLeg, pose, "rightLeg", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(leftEar, pose, "leftEar", p);
        AmSleepPoses.apply(rightEar, pose, "rightEar", p);
    }
}
