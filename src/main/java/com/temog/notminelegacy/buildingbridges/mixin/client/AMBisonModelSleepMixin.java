package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityBison;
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
 * Wave 3a sleep pose of the AM bison (lying on its belly, legs folded under, head down with the muzzle on the ground between the forelegs) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of
 * the typed {@code setupAnim(EntityBison, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#BISON} table is blended towards its sleep value by the
 * eased progress. Same pattern as the wave-2 model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3/tools/am_sleep_fk_w3a.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelBison", remap = false)
public abstract class AMBisonModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox torso;
    @Shadow(remap = false) @Final private AdvancedModelBox left_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox right_arm;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox beard;
    @Shadow(remap = false) @Final private AdvancedModelBox left_ear;
    @Shadow(remap = false) @Final private AdvancedModelBox right_ear;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityBison;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityBison mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.BISON);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.BISON;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(torso, pose, "torso", p);
        AmSleepPoses.apply(left_arm, pose, "left_arm", p);
        AmSleepPoses.apply(right_arm, pose, "right_arm", p);
        AmSleepPoses.apply(left_leg, pose, "left_leg", p);
        AmSleepPoses.apply(right_leg, pose, "right_leg", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(beard, pose, "beard", p);
        AmSleepPoses.apply(left_ear, pose, "left_ear", p);
        AmSleepPoses.apply(right_ear, pose, "right_ear", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
    }
}
