package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CrocodileDeathRollMath;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Crocodile-only: makes a death-rolling Crocodile's grabbed victim visibly tumble along with it,
 * instead of just riding along rigidly while the croc's own body barrel-rolls around them.
 *
 * <p>Confirmed directly from {@code ModelCrocodile.animate()} (not guessed): the death-roll spin is
 * a pure client-side render effect — {@code animator.setAnimation(EntityCrocodile.ANIMATION_DEATHROLL);
 * animator.startKeyframe(30); animator.rotate(body, 0, 0, Maths.rad(-360 * 3));} rotates the
 * {@code body} model part 3 full turns over a 30-tick keyframe (of the animation's 40-tick total
 * duration, the remaining 10 ticks holding at the now-integral-multiple-of-360, i.e. visually
 * neutral, rotation). Crucially this is a rotation on the model's own Z axis in Citadel's local
 * space, i.e. around the crocodile's own forward/longitudinal axis, matching a real death roll —
 * the entity's actual {@code getYRot()}/{@code getXRot()} are never touched, so nothing about the
 * roll is visible outside the model itself, and — since the jaw-offset grab seat places the victim
 * relative to the croc's yaw — nothing carries this motion onto whoever it's holding.
 *
 * <p>Ported the same rotation onto the victim's own render: a {@code LivingEntityRenderer} HEAD/
 * RETURN wrap (matches this project's established model-swap pattern, e.g.
 * {@code AerbunnyModelSwapMixin}), gated on the rendered entity currently riding an
 * {@code EntityCrocodile} whose {@code getAnimation() == ANIMATION_DEATHROLL}.
 *
 * <p><b>Why the previous axis-aligned-to-{@code croc.yBodyRot} version only matched "some of the
 * time" (root-caused from decompiled vanilla sources, not guessed):</b> vanilla's own
 * {@code LivingEntityRenderer.render()} only re-faces a passenger to match its mount's body yaw
 * when {@code entity.getVehicle().shouldRiderSit()} is {@code true} (the {@code f = Mth.rotLerp(
 * partialTick, vehicle.yBodyRotO, vehicle.yBodyRot)} substitution guarded by {@code shouldSit} at
 * {@code LivingEntityRenderer.render()}, roughly lines 56-81 of the mapped-official source).
 * {@code EntityCrocodile.shouldRiderSit()} hardcodes {@code return false;}, its
 * {@code getControllingPassenger()} returns {@code null}, and its own {@code positionRider()}
 * calls {@code passenger.setPos(...)} only — never {@code setYRot}/{@code setYBodyRot}. So
 * nothing, anywhere, ever forces a Crocodile's grip victim to face the same way as the croc: the
 * body-facing vanilla actually renders with is the <i>victim's own</i>
 * {@code Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)} — free player mouselook for
 * a player victim, or that mob's own unrelated AI look-yaw for a mob victim. The previous
 * align-to-{@code croc.yBodyRot}/roll/un-align-to-{@code croc.yBodyRot} wrapper implicitly assumed
 * the body it was wrapping already faced the croc — true only at the instant the victim's own yaw
 * happens to coincide with the croc's (e.g. right at grab-time) — so everywhere else, rolling
 * around a croc-facing axis while the body underneath still visually faces its own independent yaw
 * read as an off-axis wobble instead of a clean single-axis barrel roll.</p>
 *
 * <p><b>Fix:</b> since nothing else pins the victim's facing to the croc, this mixin does it
 * directly — replacing, not just wrapping, vanilla's body-facing term for the duration of the roll.
 * Let {@code Yv = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)} (exactly what
 * vanilla is about to apply as {@code Axis.YP.rotationDegrees(180 - Yv)} later in this same
 * {@code render()} call) and {@code Yc} the same interpolated formula applied to the croc. The HEAD
 * injection pre-multiplies {@code Axis.YP.rotationDegrees(180 - Yc)}, sandwiches the pivoted roll,
 * then appends {@code Axis.YP.rotationDegrees(Yv - 180)} — chosen to exactly cancel vanilla's own
 * {@code Y(180 - Yv)} term algebraically (same-axis rotations add: {@code Y(Yv-180) * Y(180-Yv) =
 * Y(0)}), leaving a net {@code Y(180-Yc) * Z(-angle)}: the model rolled around its own local
 * forward axis, then oriented to face the croc — mirroring how {@code ModelCrocodile.animate()}
 * rolls the croc's own {@code body} part in local space before the mob-level yaw rotation applies,
 * and matching exactly what "match the roll direction, plane, and speed of the croc's death roll"
 * means: the victim's facing is no longer its own during the roll, it's the croc's. Both
 * {@code Yv} and {@code Yc} use the same {@code partialTick}-interpolated formula vanilla itself
 * uses (not the previous version's raw, uninterpolated {@code croc.yBodyRot}), so the cancellation
 * is exact on every frame, not just on whole ticks. Pivoted at roughly the victim's own vertical
 * center ({@code getBbHeight() / 2}) rather than their feet — translation along {@code Y} commutes
 * with rotation about {@code Y}, so bracketing only the {@code Z} roll with the pivot translate
 * (rather than the whole sequence) is equivalent and keeps the two {@code Y} corrections adjacent
 * to the terms they're algebraically paired with.</p>
 *
 * <p>The angle math ({@code getAnimationTick()} → degrees-rolled-so-far, mirroring
 * {@code ModelCrocodile.animate()}'s own 30-tick linear ramp / 10-tick hold within the 40-tick
 * {@code ANIMATION_DEATHROLL} cycle) lives in {@code CrocodileDeathRollMath}, shared with
 * {@code CrocodileDeathRollCameraEvents} (the POV counterpart below) so the two can never drift out
 * of speed/phase with each other. {@code getAnimationTick()} isn't guaranteed to reset to 0 between
 * successive rolls (Citadel-internal, not visible from AM's own source), hence the {@code % 40}
 * normalization there rather than assuming any particular raw starting value. The roll angle is
 * negated ({@code -angle}) to match the model's own {@code Maths.rad(-360 * rolls)} sign; if the
 * tumble still reads as spinning the wrong way in-game, flipping that single sign is the one
 * remaining knob.
 *
 * <p><b>POV:</b> this mixin only affects how the gripped victim's own model is rendered — for
 * other players/mobs watching (third person), or the local player watching themselves in third
 * person. It has no effect on what a first-person local player sees, since their own model isn't
 * rendered from their own camera. {@code CrocodileDeathRollCameraEvents} covers that case
 * separately, by rolling the camera itself (via Forge's {@code ViewportEvent.ComputeCameraAngles})
 * rather than a model — gated to first-person specifically so the two effects don't stack (in third
 * person the model roll alone is already the full effect; adding camera roll on top would double
 * the rotation the player perceives).
 *
 * <p>Only registered/applied when {@code alexsmobs} is loaded (see
 * {@code BuildingBridgesMixinPlugin}) — Alligator's own death-roll port
 * ({@code NaturalistAlligatorCombatMixin}) is a damage-tick-only port with no equivalent spin
 * animation to mirror, and was explicitly out of scope for this feature.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class CrocodileDeathRollSpinMixin {

    @Unique
    private static final ThreadLocal<Deque<Boolean>> bb$spinStack = ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
        method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD")
    )
    private void bb$startDeathRollSpin(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        EntityCrocodile croc = CrocodileDeathRollMath.deathRollMountOf(entity);
        if (croc == null) {
            bb$spinStack.get().push(false);
            return;
        }
        bb$spinStack.get().push(true);

        float angle = CrocodileDeathRollMath.rollDegrees(croc, partialTick);
        float pivotY = entity.getBbHeight() / 2F;

        // Same interpolation vanilla itself uses for body-facing (LivingEntityRenderer.render()),
        // applied to both the victim (to cancel vanilla's own victim-yaw term below) and the croc
        // (to replace it with the croc's facing) — see class doc for the full derivation.
        float victimYaw = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
        float crocYaw = Mth.rotLerp(partialTick, croc.yBodyRotO, croc.yBodyRot);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - crocYaw));
        poseStack.translate(0.0, pivotY, 0.0);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-angle));
        poseStack.translate(0.0, -pivotY, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(victimYaw - 180.0F));
    }

    @Inject(
        method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("RETURN")
    )
    private void bb$endDeathRollSpin(
            LivingEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        Deque<Boolean> stack = bb$spinStack.get();
        if (!stack.isEmpty() && stack.pop()) {
            poseStack.popPose();
        }
    }
}
