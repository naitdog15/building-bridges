package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityManedWolf;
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
 * Wave 2 sleep pose of the AM maned wolf (canid curl, head on the forepaw) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of the
 * typed {@code setupAnim(EntityManedWolf, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#MANED_WOLF} table is blended towards its sleep value by the
 * eased progress. Same pattern as the B2 {@code AMRaccoonModelSleepMixin}; see {@link AmSleepPoses} for the rule, and
 * wave-2/tools/am_sleep_fk_w2.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelManedWolf", remap = false)
public abstract class AMManedWolfModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox left_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox right_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;
    @Shadow(remap = false) @Final private AdvancedModelBox neck;
    @Shadow(remap = false) @Final private AdvancedModelBox head_pivot;
    @Shadow(remap = false) @Final private AdvancedModelBox left_ear_pivot;
    @Shadow(remap = false) @Final private AdvancedModelBox right_ear_pivot;
    @Shadow(remap = false) @Final private AdvancedModelBox head;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityManedWolf;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityManedWolf mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.MANED_WOLF);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.MANED_WOLF;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(left_arm, pose, "left_arm", p);
        AmSleepPoses.apply(right_arm, pose, "right_arm", p);
        AmSleepPoses.apply(left_leg, pose, "left_leg", p);
        AmSleepPoses.apply(right_leg, pose, "right_leg", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(neck, pose, "neck", p);
        AmSleepPoses.apply(head_pivot, pose, "head_pivot", p);
        AmSleepPoses.apply(left_ear_pivot, pose, "left_ear_pivot", p);
        AmSleepPoses.apply(right_ear_pivot, pose, "right_ear_pivot", p);
        AmSleepPoses.apply(head, pose, "head", p);
    }
}
