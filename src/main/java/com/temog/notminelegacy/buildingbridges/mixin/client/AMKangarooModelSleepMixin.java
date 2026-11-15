package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityKangaroo;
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
 * Wave 2 sleep pose of the AM kangaroo (lying on its side) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of the
 * typed {@code setupAnim(EntityKangaroo, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#KANGAROO} table is blended towards its sleep value by the
 * eased progress. Same pattern as the B2 {@code AMRaccoonModelSleepMixin}; see {@link AmSleepPoses} for the rule, and
 * wave-2/tools/am_sleep_fk_w2.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are public final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelKangaroo", remap = false)
public abstract class AMKangarooModelSleepMixin {

    @Shadow(remap = false) @Final public AdvancedModelBox body;
    @Shadow(remap = false) @Final public AdvancedModelBox leg_left;
    @Shadow(remap = false) @Final public AdvancedModelBox leg_right;
    @Shadow(remap = false) @Final public AdvancedModelBox arm_left;
    @Shadow(remap = false) @Final public AdvancedModelBox arm_right;
    @Shadow(remap = false) @Final public AdvancedModelBox neck;
    @Shadow(remap = false) @Final public AdvancedModelBox head;
    @Shadow(remap = false) @Final public AdvancedModelBox ear_left;
    @Shadow(remap = false) @Final public AdvancedModelBox ear_right;
    @Shadow(remap = false) @Final public AdvancedModelBox tail1;
    @Shadow(remap = false) @Final public AdvancedModelBox tail2;
    @Shadow(remap = false) @Final public AdvancedModelBox chest;
    @Shadow(remap = false) @Final public AdvancedModelBox knee_left;
    @Shadow(remap = false) @Final public AdvancedModelBox knee_right;
    @Shadow(remap = false) @Final public AdvancedModelBox foot_left;
    @Shadow(remap = false) @Final public AdvancedModelBox foot_right;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityKangaroo;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityKangaroo mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.KANGAROO);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.KANGAROO;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(leg_left, pose, "leg_left", p);
        AmSleepPoses.apply(leg_right, pose, "leg_right", p);
        AmSleepPoses.apply(arm_left, pose, "arm_left", p);
        AmSleepPoses.apply(arm_right, pose, "arm_right", p);
        AmSleepPoses.apply(neck, pose, "neck", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(ear_left, pose, "ear_left", p);
        AmSleepPoses.apply(ear_right, pose, "ear_right", p);
        AmSleepPoses.apply(tail1, pose, "tail1", p);
        AmSleepPoses.apply(tail2, pose, "tail2", p);
        AmSleepPoses.apply(chest, pose, "chest", p);
        AmSleepPoses.apply(knee_left, pose, "knee_left", p);
        AmSleepPoses.apply(knee_right, pose, "knee_right", p);
        AmSleepPoses.apply(foot_left, pose, "foot_left", p);
        AmSleepPoses.apply(foot_right, pose, "foot_right", p);
    }
}
