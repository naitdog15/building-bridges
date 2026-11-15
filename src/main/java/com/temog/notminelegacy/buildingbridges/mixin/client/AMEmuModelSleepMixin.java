package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityEmu;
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
 * Wave 3b/3c sleep pose of the AM emu (sitting on its folded legs, neck folded back, head resting on its back) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips).
 * TAIL of the typed {@code setupAnim(EntityEmu, FFFFF)}, after AM's own posing (AM resets to the default pose at the
 * start of every {@code setupAnim}): every bone of the {@link AmSleepPoses#EMU} table is blended towards its sleep
 * value by the eased progress. Same pattern as the wave-3a model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3bc/java-am/tools/am_sleep_fk_w3bc.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelEmu", remap = false)
public abstract class AMEmuModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox leg_left;
    @Shadow(remap = false) @Final private AdvancedModelBox leg_right;
    @Shadow(remap = false) @Final private AdvancedModelBox legfur_left;
    @Shadow(remap = false) @Final private AdvancedModelBox legfur_right;
    @Shadow(remap = false) @Final private AdvancedModelBox foot_left;
    @Shadow(remap = false) @Final private AdvancedModelBox foot_right;
    @Shadow(remap = false) @Final private AdvancedModelBox neck1;
    @Shadow(remap = false) @Final private AdvancedModelBox neck2;
    @Shadow(remap = false) @Final private AdvancedModelBox headPivot;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox beak;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityEmu;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityEmu mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.EMU);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.EMU;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(leg_left, pose, "leg_left", p);
        AmSleepPoses.apply(leg_right, pose, "leg_right", p);
        AmSleepPoses.apply(legfur_left, pose, "legfur_left", p);
        AmSleepPoses.apply(legfur_right, pose, "legfur_right", p);
        AmSleepPoses.apply(foot_left, pose, "foot_left", p);
        AmSleepPoses.apply(foot_right, pose, "foot_right", p);
        AmSleepPoses.apply(neck1, pose, "neck1", p);
        AmSleepPoses.apply(neck2, pose, "neck2", p);
        AmSleepPoses.apply(headPivot, pose, "headPivot", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(beak, pose, "beak", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
    }
}
