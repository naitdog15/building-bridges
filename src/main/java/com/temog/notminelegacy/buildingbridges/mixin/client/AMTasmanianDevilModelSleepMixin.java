package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityTasmanianDevil;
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
 * Wave B2 sleep pose of the AM tasmanian devil (Citadel {@code AdvancedEntityModel}, hand-posed, no clips). TAIL of
 * the typed {@code setupAnim(EntityTasmanianDevil, FFFFF)}: every bone of the {@link AmSleepPoses#TASMANIAN_DEVIL}
 * table is blended towards its sleep value by the eased progress. The table reuses the bask pose's body drop and leg
 * fold direction as its lower body, but its values are absolute. So AM's own sit/bask terms (which the server side
 * also keeps off while asleep: {@code AMTasmanianDevilSleepStateMixin}) and {@code faceTarget} are overridden at
 * full progress. See {@link AmSleepPoses}.
 *
 * <p>Targeting as {@code ModelRhinocerosSleepMixin}: the typed method keeps its readable name in the shipped jar
 * (javap alexsmobs-1.22.9; only the bridge is {@code m_6973_}). The bone fields are {@code private final}
 * and readable-named (javap). {@code @Pseudo}, string target, {@code remap = false}, {@code require = 0}; gated on
 * alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelTasmanianDevil", remap = false)
public abstract class AMTasmanianDevilModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox body;
    @Shadow(remap = false) @Final private AdvancedModelBox armLeft;
    @Shadow(remap = false) @Final private AdvancedModelBox armRight;
    @Shadow(remap = false) @Final private AdvancedModelBox legLeft;
    @Shadow(remap = false) @Final private AdvancedModelBox legRight;
    @Shadow(remap = false) @Final private AdvancedModelBox head;
    @Shadow(remap = false) @Final private AdvancedModelBox earLeft;
    @Shadow(remap = false) @Final private AdvancedModelBox earRight;
    @Shadow(remap = false) @Final private AdvancedModelBox tail;

    @Inject(method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityTasmanianDevil;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(EntityTasmanianDevil devil, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        float p = AmSleepPoses.progress(devil, ageInTicks, AmSleepPoses.Sleeper.TASMANIAN_DEVIL);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.TASMANIAN_DEVIL;
        AmSleepPoses.apply(body, pose, "body", p);
        AmSleepPoses.apply(armLeft, pose, "armLeft", p);
        AmSleepPoses.apply(armRight, pose, "armRight", p);
        AmSleepPoses.apply(legLeft, pose, "legLeft", p);
        AmSleepPoses.apply(legRight, pose, "legRight", p);
        AmSleepPoses.apply(head, pose, "head", p);
        AmSleepPoses.apply(earLeft, pose, "earLeft", p);
        AmSleepPoses.apply(earRight, pose, "earRight", p);
        AmSleepPoses.apply(tail, pose, "tail", p);
    }
}
