package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityAnaconda;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.client.sleep.AmSleepPoses;
import net.minecraft.world.entity.LivingEntity;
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
 * Wave 3b sleep pose of the AM anaconda HEAD (still, jaw closed on the ground). {@code ModelAnaconda} is one class for
 * the head and every body segment (it builds different boxes per {@code AnacondaPartIndex}); only the head instance has
 * a {@code jaw}, and AM itself poses the head only when {@code jaw != null && entity instanceof EntityAnaconda}. This
 * mixin uses the same test, so the segment renderers ({@code RenderAnacondaPart}, entity {@code EntityAnacondaPart})
 * are never touched. The body's loose coil is not a model pose: the segments are separate entities, curled on the server
 * by {@code AMAnacondaSleepStateMixin}.
 *
 * <p>TAIL of the typed {@code setupAnim(LivingEntity, FFFFF)} (the class is generic {@code <T extends LivingEntity>}, so
 * the declared method erases to {@code LivingEntity}; the bridge is SRG {@code m_6973_}, javap alexsmobs-1.22.9). The
 * {@link AmSleepPoses#ANACONDA} zero rows cancel the look, the slither offset, the jaw walk and the strangle gape. Fields
 * (javap): {@code part} private final, {@code jaw} private (not final; null on segment models). {@code @Pseudo}, string
 * target, {@code remap = false}, {@code require = 0}; gated on alexsmobs in {@code BuildingBridgesMixinPlugin}.
 */
@OnlyIn(Dist.CLIENT)
@Pseudo
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelAnaconda", remap = false)
public abstract class AMAnacondaModelSleepMixin {

    @Shadow(remap = false) @Final private AdvancedModelBox part;
    @Shadow(remap = false) private AdvancedModelBox jaw;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            at = @At("TAIL"), remap = false, require = 0)
    private void bb$sleepPose(LivingEntity mob, float limbSwing, float limbSwingAmount, float ageInTicks,
                              float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (jaw == null || !(mob instanceof EntityAnaconda)) return;
        float p = AmSleepPoses.progress(mob, ageInTicks, AmSleepPoses.Sleeper.ANACONDA);
        if (p <= 0.0F) return;
        var pose = AmSleepPoses.ANACONDA;
        AmSleepPoses.apply(part, pose, "part", p);
        AmSleepPoses.apply(jaw, pose, "jaw", p);
    }
}
