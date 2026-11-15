package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityTusklin;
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
 * Wave 3a sleep pose of the AM tusklin (lying on its belly, legs folded under, snout resting on the ground, tusks clear of it) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of
 * the typed {@code setupAnim(EntityTusklin, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#TUSKLIN} table is blended towards its sleep value by the
 * eased progress. Same pattern as the wave-2 model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3/tools/am_sleep_fk_w3a.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelTusklin", remap = false)
public abstract class AMTusklinModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox torso;
    @Shadow(remap = false) @Final private AdvancedModelBox arm_left;
    @Shadow(remap = false) @Final private AdvancedModelBox arm_right;
    @Shadow(remap = false) @Final private AdvancedModelBox leg_left;
    @Shadow(remap = false) @Final private AdvancedModelBox leg_right;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox ear_left;
    @Shadow(remap = false) @Final private AdvancedModelBox ear_right;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityTusklin;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityTusklin mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.TUSKLIN);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.TUSKLIN;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(torso, pose, "torso", p);
        AmSleepPoses.apply(arm_left, pose, "arm_left", p);
        AmSleepPoses.apply(arm_right, pose, "arm_right", p);
        AmSleepPoses.apply(leg_left, pose, "leg_left", p);
        AmSleepPoses.apply(leg_right, pose, "leg_right", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(ear_left, pose, "ear_left", p);
        AmSleepPoses.apply(ear_right, pose, "ear_right", p);
    }
}
