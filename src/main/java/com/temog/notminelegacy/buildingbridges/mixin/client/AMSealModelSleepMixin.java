package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntitySeal;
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
 * Wave 2 sleep pose of the AM seal (head down, flippers tucked) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of the
 * typed {@code setupAnim(EntitySeal, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#SEAL} table is blended towards its sleep value by the
 * eased progress. Same pattern as the B2 {@code AMRaccoonModelSleepMixin}; see {@link AmSleepPoses} for the rule, and
 * wave-2/tools/am_sleep_fk_w2.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are public final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelSeal", remap = false)
public abstract class AMSealModelSleepMixin {

    @Shadow(remap = false) @Final public AdvancedModelBox body;
    @Shadow(remap = false) @Final public AdvancedModelBox head;
    @Shadow(remap = false) @Final public AdvancedModelBox leftArm;
    @Shadow(remap = false) @Final public AdvancedModelBox rightArm;
    @Shadow(remap = false) @Final public AdvancedModelBox tail;
    @Shadow(remap = false) @Final public AdvancedModelBox leftLeg;
    @Shadow(remap = false) @Final public AdvancedModelBox rightLeg;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntitySeal;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntitySeal mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.SEAL);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.SEAL;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(leftArm, pose, "leftArm", p);
        AmSleepPoses.apply(rightArm, pose, "rightArm", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(leftLeg, pose, "leftLeg", p);
        AmSleepPoses.apply(rightLeg, pose, "rightLeg", p);
    }
}
