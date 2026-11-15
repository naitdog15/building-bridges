package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityGazelle;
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
 * Wave 3a sleep pose of the AM gazelle (legs folded under, head laid forward on the ground) (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of
 * the typed {@code setupAnim(EntityGazelle, FFFFF)}, after AM's own posing (AM resets to the default pose at the start of every
 * {@code setupAnim}): every bone of the {@link AmSleepPoses#GAZELLE} table is blended towards its sleep value by the
 * eased progress. Same pattern as the wave-2 model mixins; see {@link AmSleepPoses} for the rule, and
 * wave-3/tools/am_sleep_fk_w3a.py for the FK check.
 *
 * <p>javap alexsmobs-1.22.9: the typed method keeps its readable name (only the erased bridge is SRG
 * {@code m_6973_}), and the bone fields are private final with readable names. {@code @Pseudo}, string target,
 * {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelGazelle", remap = false)
public abstract class AMGazelleModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox frontlegL;
    @Shadow(remap = false) @Final private AdvancedModelBox frontlegR;
    @Shadow(remap = false) @Final private AdvancedModelBox backlegL;
    @Shadow(remap = false) @Final private AdvancedModelBox backlegR;
    @Shadow(remap = false) @Final private AdvancedModelBox neck;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;
    @Shadow(remap = false) @Final private AdvancedModelBox earL;
    @Shadow(remap = false) @Final private AdvancedModelBox earR;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityGazelle;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityGazelle mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.GAZELLE);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.GAZELLE;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(frontlegL, pose, "frontlegL", p);
        AmSleepPoses.apply(frontlegR, pose, "frontlegR", p);
        AmSleepPoses.apply(backlegL, pose, "backlegL", p);
        AmSleepPoses.apply(backlegR, pose, "backlegR", p);
        AmSleepPoses.apply(neck, pose, "neck", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(earL, pose, "earL", p);
        AmSleepPoses.apply(earR, pose, "earR", p);
    }
}
