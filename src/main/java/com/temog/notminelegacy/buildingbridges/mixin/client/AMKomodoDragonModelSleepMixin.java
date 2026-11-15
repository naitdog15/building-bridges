package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityKomodoDragon;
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
 * Wave 3b/3c sleep pose of the AM komodo dragon (flat prone, legs sprawled, chin on the ground, tail curved round) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips).
 * TAIL of the typed {@code setupAnim(EntityKomodoDragon, FFFFF)}, after AM's own posing (AM resets to the default pose at the
 * start of every {@code setupAnim}): every bone of the {@link AmSleepPoses#KOMODO_DRAGON} table is blended towards its sleep
 * value by the eased progress. Same pattern as the wave-3a model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3bc/java-am/tools/am_sleep_fk_w3bc.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelKomodoDragon", remap = false)
public abstract class AMKomodoDragonModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox neck;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox tongue;
    @Shadow(remap = false) @Final private AdvancedModelBox left_shoulder;
    @Shadow(remap = false) @Final private AdvancedModelBox right_shoulder;
    @Shadow(remap = false) @Final private AdvancedModelBox left_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox right_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox left_hip;
    @Shadow(remap = false) @Final private AdvancedModelBox right_hip;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox tail1;
    @Shadow(remap = false) @Final private AdvancedModelBox tail2;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityKomodoDragon;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityKomodoDragon mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.KOMODO_DRAGON);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.KOMODO_DRAGON;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(neck, pose, "neck", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(tongue, pose, "tongue", p);
        AmSleepPoses.apply(left_shoulder, pose, "left_shoulder", p);
        AmSleepPoses.apply(right_shoulder, pose, "right_shoulder", p);
        AmSleepPoses.apply(left_arm, pose, "left_arm", p);
        AmSleepPoses.apply(right_arm, pose, "right_arm", p);
        AmSleepPoses.apply(left_hip, pose, "left_hip", p);
        AmSleepPoses.apply(right_hip, pose, "right_hip", p);
        AmSleepPoses.apply(left_leg, pose, "left_leg", p);
        AmSleepPoses.apply(right_leg, pose, "right_leg", p);
        AmSleepPoses.apply(tail1, pose, "tail1", p);
        AmSleepPoses.apply(tail2, pose, "tail2", p);
    }
}
