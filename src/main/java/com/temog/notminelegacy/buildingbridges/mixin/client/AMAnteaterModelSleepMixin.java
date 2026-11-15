package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityAnteater;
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
 * Wave 3a sleep pose of the AM anteater (lying on its side, head curled back to the flank with the snout on the ground, the big tail laid over the body) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of
 * the typed {@code setupAnim(EntityAnteater, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#ANTEATER} table is blended towards its sleep value by the
 * eased progress. Same pattern as the wave-2 model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3/tools/am_sleep_fk_w3a.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are public final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelAnteater", remap = false)
public abstract class AMAnteaterModelSleepMixin {

    @Shadow(remap = false) @Final public AdvancedModelBox body;
    @Shadow(remap = false) @Final public AdvancedModelBox tail;
    @Shadow(remap = false) @Final public AdvancedModelBox head;
    @Shadow(remap = false) @Final public AdvancedModelBox snout;
    @Shadow(remap = false) @Final public AdvancedModelBox left_leg;
    @Shadow(remap = false) @Final public AdvancedModelBox right_leg;
    @Shadow(remap = false) @Final public AdvancedModelBox left_arm;
    @Shadow(remap = false) @Final public AdvancedModelBox right_arm;
    @Shadow(remap = false) @Final public AdvancedModelBox left_ear;
    @Shadow(remap = false) @Final public AdvancedModelBox right_ear;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityAnteater;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityAnteater mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.ANTEATER);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.ANTEATER;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(snout, pose, "snout", p);
        AmSleepPoses.apply(left_leg, pose, "left_leg", p);
        AmSleepPoses.apply(right_leg, pose, "right_leg", p);
        AmSleepPoses.apply(left_arm, pose, "left_arm", p);
        AmSleepPoses.apply(right_arm, pose, "right_arm", p);
        AmSleepPoses.apply(left_ear, pose, "left_ear", p);
        AmSleepPoses.apply(right_ear, pose, "right_ear", p);
    }
}
