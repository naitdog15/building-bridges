package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityRaccoon;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepPoses;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wave B2 sleep pose of the AM raccoon (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of the typed
 * {@code setupAnim(EntityRaccoon, FFFFF)}, after AM's own {@code animate()} / progress / walk / {@code faceTarget}
 * posing: every bone of the {@link AmSleepPoses#RACCOON} table is blended towards its sleep value by the eased
 * progress. See {@link AmSleepPoses} for the rule, the table and the FK check.
 *
 * <p>Targeting follows {@code ModelRhinocerosSleepMixin}: javap alexsmobs-1.22.9 shows the typed method keeps its
 * readable name {@code setupAnim} in the shipped jar (only the erased bridge is SRG {@code m_6973_}), so
 * {@code remap = false} with the readable descriptor works in dev and production. The bone fields are public and
 * readable-named (javap). {@code @Pseudo}, string target, {@code require = 0}; gated on alexsmobs in
 * {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelRaccoon", remap = false)
public abstract class AMRaccoonModelSleepMixin {

    @Shadow(remap = false) public AdvancedModelBox body;
    @Shadow(remap = false) public AdvancedModelBox tail;
    @Shadow(remap = false) public AdvancedModelBox arm_left;
    @Shadow(remap = false) public AdvancedModelBox arm_right;
    @Shadow(remap = false) public AdvancedModelBox leg_left;
    @Shadow(remap = false) public AdvancedModelBox leg_right;
    @Shadow(remap = false) public AdvancedModelBox head;
    @Shadow(remap = false) public AdvancedModelBox ear_left;
    @Shadow(remap = false) public AdvancedModelBox ear_right;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityRaccoon;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityRaccoon raccoon, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(raccoon, ageInTicks, AmSleepPoses.Sleeper.RACCOON);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.RACCOON;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
        AmSleepPoses.apply(arm_left, pose, "arm_left", p);
        AmSleepPoses.apply(arm_right, pose, "arm_right", p);
        AmSleepPoses.apply(leg_left, pose, "leg_left", p);
        AmSleepPoses.apply(leg_right, pose, "leg_right", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(ear_left, pose, "ear_left", p);
        AmSleepPoses.apply(ear_right, pose, "ear_right", p);
    }
}
