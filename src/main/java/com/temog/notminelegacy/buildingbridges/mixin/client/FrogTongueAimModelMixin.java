package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IFrogTongueAim;
import net.minecraft.client.model.FrogModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.frog.Frog;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces vanilla {@code FrogModel}'s fixed, forward-and-down {@code FROG_TONGUE} keyframe
 * animation with a dynamically aimed, dynamically stretched tongue whenever
 * {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.FrogFlyHuntGoal} has an active
 * air-catch in progress (see {@link IFrogTongueAim}'s javadoc for why vanilla's own animation
 * can't reach an airborne target). Injects at {@code TAIL} — after all of vanilla's own
 * {@code this.animate(...)} calls — so this unconditionally overwrites whatever those calls just
 * set on {@code head}/{@code tongue}, rather than fighting them.
 *
 * <p>{@code head} and {@code tongue} are SIBLING {@code ModelPart}s (both children of
 * {@code body}), not parent/child, so both need the aim rotation applied independently for the
 * tongue to visually originate from the mouth.
 *
 * <p>Sign conventions are borrowed directly from vanilla: {@code pitchDeg}/{@code yawOffsetDeg}
 * use the same convention as {@code LookControl#getXRotD}/{@code #getYRotD} (which
 * {@code FrogFlyHuntGoal} computes with verbatim), and the model-space pitch is negated to match
 * vanilla's own {@code FROG_TONGUE} keyframe (a ground-food catch pitches the head/tongue
 * {@code -60°}, i.e. model-space is the negative of the "look down" positive-pitch convention).
 */
@Mixin(FrogModel.class)
public abstract class FrogTongueAimModelMixin {

    /** {@code FrogModel}'s "tongue" cube z-extent (7 px) at scale 1, in blocks — the length the
     *  stretch scale factor is relative to. */
    private static final float TONGUE_BASE_LENGTH_BLOCKS = 7.0F / 16.0F;

    private static final float TONGUE_PITCH_CLAMP_DEG = 85.0F;
    private static final float TONGUE_YAW_CLAMP_DEG = 65.0F;
    private static final float HEAD_PITCH_CLAMP_DEG = 45.0F;
    private static final float HEAD_YAW_CLAMP_DEG = 35.0F;

    @Shadow @Final private ModelPart head;
    @Shadow @Final private ModelPart tongue;

    @Inject(
        method = "setupAnim(Lnet/minecraft/world/entity/animal/frog/Frog;FFFFF)V",
        at = @At("TAIL"))
    private void nml$aimTongueAtTarget(Frog frog, float limbSwing, float limbSwingAmount,
                                        float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(frog instanceof IFrogTongueAim aim) || !aim.nml$isTongueAimActive()) {
            return;
        }

        float t = aim.nml$getTongueProgress();
        float pitchDeg = Mth.clamp(-aim.nml$getTonguePitchDeg(), -TONGUE_PITCH_CLAMP_DEG, TONGUE_PITCH_CLAMP_DEG);
        float yawDeg = Mth.clamp(aim.nml$getTongueYawOffsetDeg(), -TONGUE_YAW_CLAMP_DEG, TONGUE_YAW_CLAMP_DEG);
        float headPitchDeg = Mth.clamp(pitchDeg, -HEAD_PITCH_CLAMP_DEG, HEAD_PITCH_CLAMP_DEG);
        float headYawDeg = Mth.clamp(yawDeg, -HEAD_YAW_CLAMP_DEG, HEAD_YAW_CLAMP_DEG);

        this.head.xRot = (float) Math.toRadians(headPitchDeg) * t;
        this.head.yRot = (float) Math.toRadians(headYawDeg) * t;

        this.tongue.xRot = (float) Math.toRadians(pitchDeg) * t;
        this.tongue.yRot = (float) Math.toRadians(yawDeg) * t;
        float fullLengthScale = aim.nml$getTongueDistance() / TONGUE_BASE_LENGTH_BLOCKS;
        this.tongue.xScale = Mth.lerp(t, 1.0F, 0.4F);
        this.tongue.yScale = 1.0F;
        this.tongue.zScale = Mth.lerp(t, 1.0F, fullLengthScale);
    }
}
