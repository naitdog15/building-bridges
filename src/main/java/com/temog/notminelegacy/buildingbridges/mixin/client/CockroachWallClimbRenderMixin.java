package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMoveMode;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMovementState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature 5 (wall climb) render — plan §1/§4.4. Vanilla target ({@code LivingEntityRenderer}),
 * genuine override territory, so official name + default remap (refmap), no {@code remap = false}.
 * Rotates ANY climbing cockroach flat against the wall it's synced as climbing, blended over the
 * mode-change age — purely a function of {@link CockroachMovementState}'s synced byte, never
 * touching the model itself (that stays {@code CockroachFlightModelMixin}'s job).
 *
 * <p>Ported from AM {@code RenderLeafcutterAnt.setupRotations}'s "translate to a pivot, rotate,
 * translate back" idiom (that class replaces {@code setupRotations} outright; this one only adds a
 * TAIL on top of vanilla's own body).
 *
 * <h3>Frame at TAIL (plan §4.4)</h3>
 * Vanilla's own {@code setupRotations} body has already applied
 * {@code mulPose(YP(180 - rotationYaw))} (and nothing else, for a non-sleeping, non-dying,
 * non-spin-attacking mob — the only branches a cockroach ever takes). At this point the local frame
 * is: {@code +Y} up, the entity's forward is local {@code -Z}, feet at the origin — <b>before</b>
 * the caller's later {@code scale(-1,-1,1)}, {@code RenderCockroach}'s own 0.85 scale and
 * {@code translate(0,-1.501,0)}. Nothing this injector does needs to account for those later
 * ops: they're a fixed mirror/uniform-scale/shift applied on top of whatever orientation we leave
 * behind, not an additional rotation.
 *
 * <h3>Transform (plan §4.4, in order)</h3>
 * <ol>
 *   <li>Re-yaw to the climbed face: {@code mulPose(YP(rotLerp(b, 0, rotationYaw - face.toYRot())))}.
 *       At {@code b=0} this is a no-op (trust vanilla's own body-yaw term); at {@code b=1}, composed
 *       with vanilla's already-applied {@code YP(180-rotationYaw)}, the two {@code rotationYaw}
 *       terms cancel algebraically, leaving exactly {@code YP(180 - face.toYRot())} — i.e. "as if
 *       the entity's body yaw were the climbed face", regardless of whatever the client's own body
 *       yaw has drifted to while climbing (a climbing roach's normal look/nav-driven yaw is pinned
 *       to the face server-side anyway — see {@code CockroachWallClimbGoal#pinClimbYaw} — but this
 *       makes the render robust to any client-side interpolation lag on top of that).</li>
 *   <li>Translate to the pivot {@code (0, PIVOT_Y, -PIVOT_Z)}.</li>
 *   <li>{@code mulPose(XP(90° * b))}: nose up, belly toward local {@code -Z} (the wall) — verified
 *       algebraically (a +90° rotation about X sends the belly-down direction {@code (0,-1,0)} to
 *       {@code (0,0,-1)} and the nose-forward direction {@code (0,0,-1)} to {@code (0,1,0)}).</li>
 *   <li>Translate back.</li>
 * </ol>
 *
 * <h3>Choosing PIVOT_Y / PIVOT_Z</h3>
 * The one hard target (plan §4.4): at {@code b=1} the belly plane (local {@code y ≈ 0} — the roach's
 * belly sits right at its own feet, per the model's own extents) must land at local
 * {@code z = -halfWidth + BELLY_WALL_GAP} (touching the wall; the entity's centre is {@code halfWidth}
 * from it). Working the sandwich transform through algebraically for a point at
 * {@code (0, y, z)}: {@code z_final = y - PIVOT_Y - PIVOT_Z}, so with {@code y ≈ 0} this needs
 * {@code PIVOT_Y + PIVOT_Z = halfWidth - BELLY_WALL_GAP} exactly. That leaves one free choice, spent
 * on the plan's soft goal ("the model's vertical extent is centred on the bbox, no part poking
 * through the wall or below the feet at the start of the climb"): {@code PIVOT_Y = bbHeight / 2}
 * (the bbox's own vertical centre) is the natural pivot height for that, with {@code PIVOT_Z} then
 * solved from the hard equation above. Both use the roach's REAL {@code getBbWidth()}/
 * {@code getBbHeight()} rather than hardcoded numbers so this stays correct if scale ever changes
 * (babies never climb — plan D9 is flight-only, but wall climb has no equivalent baby veto stated,
 * so this stays scale-safe regardless). Per the plan's own Risks section this pivot is hand-derived
 * from the model's stated extents, not measured in-game — it may want a small nudge once someone has
 * eyes on it climbing.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class CockroachWallClimbRenderMixin {

    /** Blend-in/out duration, both directions (plan §4.4: "b = min(age/4, 1)"). */
    @Unique
    private static final float BLEND_TICKS = 4.0F;
    /** The gap left between the belly plane and the wall face at full blend (plan §4.4). */
    @Unique
    private static final double BELLY_WALL_GAP = 0.02D;

    @Inject(
            method = "setupRotations(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",
            at = @At("TAIL")
    )
    private void buildingbridges$rotateForWallClimb(
            LivingEntity entity, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTicks,
            CallbackInfo ci) {
        if (!(entity instanceof CockroachMovementState state)) {
            return;
        }
        Direction face = state.buildingbridges$getRenderClimbFace();
        if (face == Direction.DOWN) {
            return;
        }

        float age = state.buildingbridges$getModeAge(partialTicks);
        float raw;
        if (state.buildingbridges$getMoveMode() == CockroachMoveMode.CLIMB) {
            raw = Math.min(age / BLEND_TICKS, 1.0F);
        } else if (state.buildingbridges$getPreviousMoveMode() == CockroachMoveMode.CLIMB) {
            raw = 1.0F - Math.min(age / BLEND_TICKS, 1.0F);
        } else {
            // Neither currently nor previously CLIMB — a stale render-climb-face left over from
            // before the last full WALK blend-out completed (getRenderClimbFace's own fallback
            // chain only clears to DOWN on the NEXT mode change after that). Nothing to draw.
            return;
        }
        if (raw <= 0.0F) {
            return;
        }
        float b = smoothstep(raw);

        float yaw = Mth.rotLerp(b, 0.0F, rotationYaw - face.toYRot());
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));

        double halfWidth = entity.getBbWidth() / 2.0D;
        double pivotY = entity.getBbHeight() / 2.0D;
        double pivotZ = halfWidth - BELLY_WALL_GAP - pivotY;
        poseStack.translate(0.0D, pivotY, -pivotZ);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F * b));
        poseStack.translate(0.0D, -pivotY, pivotZ);
    }

    @Unique
    private static float smoothstep(float x) {
        return x * x * (3.0F - 2.0F * x);
    }
}
