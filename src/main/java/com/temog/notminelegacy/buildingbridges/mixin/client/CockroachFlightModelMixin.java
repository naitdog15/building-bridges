package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMoveMode;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMovementState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feature 4 (flight) + Feature 5 (climb) client-side pose — plan §1/§4.3. Wing target pose/body/leg
 * numbers are Astra's first-pass set ({@code _reference/building-bridges/docs/
 * cockroach-behaviours-2026-09-27/ASTRA-FLIGHT-ANIM.md}, 2026-09-27 Codex gpt-6-astra consult),
 * which REPLACE the plan's own placeholders for the FLY blend. The FLY flutter speed/amplitudes
 * are Astra's FOLLOW-UP set ({@code .../fix-2026-09-27/ASTRA-FLUTTER.md}, 2026-09-27 in-game
 * feedback that the first-pass flutter read as a slow shiver), which replace that first pass's
 * flutter numbers only — the wing target pose, body and legs above are untouched (FIX-PLAN §2.2:
 * Astra's follow-up target-pose widening is hedged as needing render verification, so this pass
 * keeps the ruled-safe first-pass target pose). The CLIMB blend's wing-fold/leg-cycle numbers are
 * the plan's own (§4.3(b) — Astra was asked about flight only); the leg-cycle's motion gate is
 * FIX-PLAN §2.3 (Opus lead, same consult round as ASTRA-FLUTTER.md).
 *
 * <p>Targets AM's {@code ModelCockroach} ({@code Citadel AdvancedEntityModel<EntityCockroach>}), a
 * Blockbench-style box model: model space is Y-down, the head points toward -Z, units are pixels
 * (1/16 block). This injects at the TAIL of {@code setupAnim} — after {@code resetToDefaultPose()}
 * and AM's own stock animation for this tick have already run — so every box already carries this
 * tick's "stock" pose (idle sway, walk cycle, dance, the stock off-ground wing-flinch flutter) as
 * the value to blend from/away from.
 *
 * <p>No Citadel helper calls (plan instruction) — every write below is plain {@link Mth} math
 * reproducing the plan's inferred Citadel semantics: {@code walk} -> {@code rotateAngleX},
 * {@code flap} -> {@code rotateAngleZ}, {@code swing} -> {@code rotateAngleY}, value
 * {@code cos(t*speed + offset) * degree * amount + weight * amount}, negated if invert (see
 * {@link #buildingbridges$citadelValue}).
 *
 * <p><b>Blend timing</b> (Pattern A, plan §2): both blends are derived purely from the synced
 * move-mode byte via {@link CockroachMovementState#buildingbridges$getModeAge} — no separate
 * per-entity progress counter is needed (unlike Astra's own suggested {@code flightProgress}
 * pseudocode, which this deliberately does not reproduce). {@code b} eases in over the mode's own
 * IN-tick count while the mode currently IS the target mode, and eases back out over its OUT-tick
 * count while the PREVIOUS mode WAS the target (and the current mode is not). A mode switch always
 * passes through {@code WALK} first (the shared veto set requires {@code WALK} to start any alt
 * mode), so the FLY and CLIMB "out" blends never run at the same time.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.client.model.ModelCockroach")
public abstract class CockroachFlightModelMixin {

    // -- FLY blend timing (ASTRA-FLIGHT-ANIM.md "Transition": 4 in / 5 out, smoothstep) ----------
    @Unique private static final float FLY_BLEND_IN_TICKS = 4.0F;
    @Unique private static final float FLY_BLEND_OUT_TICKS = 5.0F;

    // -- FLY wing target rotation (Astra row 1) — left wing; right mirrors Y and Z ----------------
    @Unique private static final float FLY_WING_TARGET_X = 0.20F;
    @Unique private static final float FLY_WING_TARGET_Y = 0.55F;
    @Unique private static final float FLY_WING_TARGET_Z = -0.20F;

    // -- FLY wing flutter: mirrored, synchronous beats, no harmonic. Astra's FOLLOW-UP set
    //    (ASTRA-FLUTTER.md items 1-3, 2026-09-27): 2.73 rad/tick (~8.69 Hz), Z amp 0.30, Y amp
    //    0.08, no phase offset/X term/harmonic. Supersedes the first-pass 1.80/0.10/0.04, which
    //    in-game read as a slow shiver (peak angular speed ~5x lower than this set). -------------
    @Unique private static final float FLY_FLUTTER_SPEED = 2.73F;
    @Unique private static final float FLY_FLUTTER_Z_AMPLITUDE = 0.30F;
    @Unique private static final float FLY_FLUTTER_Y_AMPLITUDE = 0.08F;

    // -- FLY body (Astra row 3) --------------------------------------------------------------------
    @Unique private static final float FLY_ROOT_PITCH_X = -0.06F;
    /** Abdomen's own rest pivot, per {@code ModelCockroach}'s constructor ({@code setPos(0, -1.6, -1)}). */
    @Unique private static final float FLY_ABDOMEN_REST_Y = -1.6F;
    @Unique private static final float FLY_ABDOMEN_REST_Z = -1.0F;
    @Unique private static final float FLY_ABDOMEN_BOB_AMPLITUDE = 0.12F;
    @Unique private static final float FLY_ABDOMEN_BOB_SPEED = 0.30F;

    // -- FLY leg deltas (Astra row 4), additive to each leg's OWN rest rotation --------------------
    @Unique private static final float FLY_LEG_FRONT_DELTA_Y = -0.25F;
    @Unique private static final float FLY_LEG_FRONT_DELTA_Z = 0.55F;
    @Unique private static final float FLY_LEG_MID_DELTA_Y = -0.18F;
    @Unique private static final float FLY_LEG_MID_DELTA_Z = 0.60F;
    @Unique private static final float FLY_LEG_BACK_DELTA_Y = -0.12F;
    @Unique private static final float FLY_LEG_BACK_DELTA_Z = 0.50F;

    // -- Each leg's own rest rotation, exactly as ModelCockroach's constructor sets it via
    //    setRotationAngle(box, x, y, z) for the LEFT leg of each pair (the right leg's rest mirrors
    //    Y and Z, same as the FLY deltas above) — hardcoded here since AdvancedModelBox exposes no
    //    "default rotation" accessor, only a default PIVOT (unused by these legs). -----------------
    @Unique private static final float REST_LEG_FRONT_Z = 0.1309F;
    @Unique private static final float REST_LEG_MID_X = -0.0436F;
    @Unique private static final float REST_LEG_MID_Y = -0.2182F;
    @Unique private static final float REST_LEG_MID_Z = 0.1309F;
    @Unique private static final float REST_LEG_BACK_X = -0.0436F;
    @Unique private static final float REST_LEG_BACK_Y = -0.5236F;
    @Unique private static final float REST_LEG_BACK_Z = 0.1745F;

    // -- CLIMB blend timing (plan §4.3(b) — Astra was not asked about climb) ----------------------
    @Unique private static final float CLIMB_BLEND_IN_TICKS = 4.0F;
    @Unique private static final float CLIMB_BLEND_OUT_TICKS = 4.0F;

    // -- CLIMB leg cycle (plan §4.3(b)): vanilla's limbSwing carries no Y delta while climbing (the
    //    ground node evaluator isn't driving it), so AM's own walk cycle freezes; this restores one
    //    by hand on rotateAngleY, at AM's stock walk speed/degree scaled by 0.9/0.7. --------------
    @Unique private static final float CLIMB_LEG_CYCLE_SPEED = 1.25F * 0.9F;
    @Unique private static final float CLIMB_LEG_CYCLE_DEGREE = 0.5F * 0.7F;

    // -- CLIMB leg-cycle motion gate (FIX-PLAN §2.3): a perch holds still for 60-200 ticks, and the
    //    stock cycle above ran unconditionally, so a percher looked like it was running in place.
    //    Below this speed the cycle is gated toward 0 (smoothstep); at/above it the cycle runs at
    //    full amplitude. Alt climb (ascend/descend) is ~0.135 b/t and a perch shuffle is ~0.07 b/t,
    //    so 0.08 sits between "shuffling" and "actually climbing". ------------------------------
    @Unique private static final float CLIMB_LEG_FULL_SPEED = 0.08F;

    @Shadow(remap = false) @Final private AdvancedModelBox left_wing;
    @Shadow(remap = false) @Final private AdvancedModelBox right_wing;
    @Shadow(remap = false) @Final private AdvancedModelBox root;
    @Shadow(remap = false) @Final private AdvancedModelBox abdomen;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg_front;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg_front;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg_mid;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg_mid;
    @Shadow(remap = false) @Final private AdvancedModelBox left_leg_back;
    @Shadow(remap = false) @Final private AdvancedModelBox right_leg_back;

    /**
     * A genuine vanilla {@code EntityModel} override, so this always runs, on top of AM's own stock
     * body, for every render. {@code remap = false} (COMPILE fix, 2026-09-27): the target class
     * ({@code ModelCockroach}) is AM's own, not vanilla, so there is no SRG mapping for this method
     * under that owner — matches every sibling AM {@code ModelXxx} setupAnim mixin in this package
     * ({@code AMFlyLandedFlutterMixin}, {@code ModelRhinocerosSleepMixin},
     * {@code ModelRhinocerosPrepareChargeMixin}), which all set this for the same reason.
     */
    @Inject(
            method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityCockroach;FFFFF)V",
            at = @At("TAIL"),
            remap = false)
    private void buildingbridges$flightAndClimbPose(EntityCockroach entity, float limbSwing, float limbSwingAmount,
            float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(entity instanceof CockroachMovementState state)) {
            return;
        }
        float partialTick = Minecraft.getInstance().getFrameTime();
        float age = state.buildingbridges$getModeAge(partialTick);
        CockroachMoveMode mode = state.buildingbridges$getMoveMode();
        CockroachMoveMode previousMode = state.buildingbridges$getPreviousMoveMode();

        float flyBlend = buildingbridges$blend(mode, previousMode, CockroachMoveMode.FLY, age,
                FLY_BLEND_IN_TICKS, FLY_BLEND_OUT_TICKS);
        float climbBlend = buildingbridges$blend(mode, previousMode, CockroachMoveMode.CLIMB, age,
                CLIMB_BLEND_IN_TICKS, CLIMB_BLEND_OUT_TICKS);
        if (flyBlend <= 0.0F && climbBlend <= 0.0F) {
            return; // fully WALK and neither blend is mid-transition — stock AM pose left untouched
        }

        if (flyBlend > 0.0F) {
            buildingbridges$applyFlyPose(ageInTicks, flyBlend);
        }
        if (climbBlend > 0.0F) {
            float legMotion = buildingbridges$climbLegMotion(entity);
            buildingbridges$applyClimbPose(ageInTicks, climbBlend, legMotion);
        }
    }

    /** FIX-PLAN §2.3: how much of the CLIMB leg cycle to show, from 0 (motionless — a perch idle
     *  or shuffle-hold tick) to 1 (a full ascend/descend stride), gated on the client entity's own
     *  last-tick displacement ({@code xo}/{@code yo}/{@code zo} are public {@link
     *  net.minecraft.world.entity.Entity} fields — no accessor or synced state needed). */
    @Unique
    private static float buildingbridges$climbLegMotion(EntityCockroach entity) {
        double dx = entity.getX() - entity.xo;
        double dy = entity.getY() - entity.yo;
        double dz = entity.getZ() - entity.zo;
        float speed = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        return buildingbridges$smoothstep(Mth.clamp(speed / CLIMB_LEG_FULL_SPEED, 0.0F, 1.0F));
    }

    /** {@code b}: eases in over {@code inTicks} while {@code mode == target}; eases back out over
     *  {@code outTicks} while {@code previousMode == target} (and {@code mode != target}); else 0. */
    @Unique
    private static float buildingbridges$blend(CockroachMoveMode mode, CockroachMoveMode previousMode,
            CockroachMoveMode target, float age, float inTicks, float outTicks) {
        if (mode == target) {
            return buildingbridges$smoothstep(Mth.clamp(age / inTicks, 0.0F, 1.0F));
        }
        if (previousMode == target) {
            return 1.0F - buildingbridges$smoothstep(Mth.clamp(age / outTicks, 0.0F, 1.0F));
        }
        return 0.0F;
    }

    @Unique
    private static float buildingbridges$smoothstep(float u) {
        return u * u * (3.0F - 2.0F * u);
    }

    /** ASTRA-FLIGHT-ANIM.md, translated 1:1: wings raised/spread and fluttered, root nose-up,
     *  abdomen rotation washed out with a bob added to its pivot, and each leg tucked relative to
     *  its OWN rest rotation (not a shared one — front/mid/back legs each rest differently). */
    @Unique
    private void buildingbridges$applyFlyPose(float t, float b) {
        if (this.left_wing.showModel) {
            buildingbridges$rot(this.left_wing, FLY_WING_TARGET_X, FLY_WING_TARGET_Y, FLY_WING_TARGET_Z, b);
            buildingbridges$rot(this.right_wing, FLY_WING_TARGET_X, -FLY_WING_TARGET_Y, -FLY_WING_TARGET_Z, b);

            this.left_wing.rotateAngleZ += buildingbridges$citadelValue(
                    t, FLY_FLUTTER_SPEED, FLY_FLUTTER_Z_AMPLITUDE, 0.0F, 0.0F, b, true);
            this.right_wing.rotateAngleZ += buildingbridges$citadelValue(
                    t, FLY_FLUTTER_SPEED, FLY_FLUTTER_Z_AMPLITUDE, 0.0F, 0.0F, b, false);
            this.left_wing.rotateAngleY += buildingbridges$citadelValue(
                    t, FLY_FLUTTER_SPEED, FLY_FLUTTER_Y_AMPLITUDE, 0.0F, 0.0F, b, false);
            this.right_wing.rotateAngleY += buildingbridges$citadelValue(
                    t, FLY_FLUTTER_SPEED, FLY_FLUTTER_Y_AMPLITUDE, 0.0F, 0.0F, b, true);
        }

        buildingbridges$rot(this.root, FLY_ROOT_PITCH_X, 0.0F, 0.0F, b);
        buildingbridges$rot(this.abdomen, 0.0F, 0.0F, 0.0F, b);
        float abdomenBobY = FLY_ABDOMEN_REST_Y + FLY_ABDOMEN_BOB_AMPLITUDE * Mth.sin(FLY_ABDOMEN_BOB_SPEED * t);
        buildingbridges$pos(this.abdomen, 0.0F, abdomenBobY, FLY_ABDOMEN_REST_Z, b);

        buildingbridges$restDelta(this.left_leg_front, 0.0F, 0.0F, REST_LEG_FRONT_Z,
                0.0F, FLY_LEG_FRONT_DELTA_Y, FLY_LEG_FRONT_DELTA_Z, b);
        buildingbridges$restDelta(this.right_leg_front, 0.0F, 0.0F, -REST_LEG_FRONT_Z,
                0.0F, -FLY_LEG_FRONT_DELTA_Y, -FLY_LEG_FRONT_DELTA_Z, b);
        buildingbridges$restDelta(this.left_leg_mid, REST_LEG_MID_X, REST_LEG_MID_Y, REST_LEG_MID_Z,
                0.0F, FLY_LEG_MID_DELTA_Y, FLY_LEG_MID_DELTA_Z, b);
        buildingbridges$restDelta(this.right_leg_mid, REST_LEG_MID_X, -REST_LEG_MID_Y, -REST_LEG_MID_Z,
                0.0F, -FLY_LEG_MID_DELTA_Y, -FLY_LEG_MID_DELTA_Z, b);
        buildingbridges$restDelta(this.left_leg_back, REST_LEG_BACK_X, REST_LEG_BACK_Y, REST_LEG_BACK_Z,
                0.0F, FLY_LEG_BACK_DELTA_Y, FLY_LEG_BACK_DELTA_Z, b);
        buildingbridges$restDelta(this.right_leg_back, REST_LEG_BACK_X, -REST_LEG_BACK_Y, -REST_LEG_BACK_Z,
                0.0F, -FLY_LEG_BACK_DELTA_Y, -FLY_LEG_BACK_DELTA_Z, b);
    }

    /** Plan §4.3(b): folds the wings back to rest (cancelling AM's own off-ground flinch flutter on
     *  a wall) and restores a leg walk-cycle on {@code rotateAngleY} that vanilla's Y-less
     *  {@code limbSwing} would otherwise freeze while climbing, using AM's own stock walk offsets
     *  and inverts (see {@code ModelCockroach.setupAnim}'s own {@code swing(..., limbSwing, ...)}
     *  calls on these same six legs). The wing fold stays on the full climb blend {@code b}
     *  (FIX-PLAN §2.3); only the leg cycle is additionally scaled by {@code legMotion}, so a
     *  perch idle/shuffle-hold tick (no real displacement) folds the wings but stops the legs from
     *  visibly running in place. */
    @Unique
    private void buildingbridges$applyClimbPose(float t, float b, float legMotion) {
        if (this.left_wing.showModel) {
            buildingbridges$rot(this.left_wing, 0.0F, 0.0F, 0.0F, b);
            buildingbridges$rot(this.right_wing, 0.0F, 0.0F, 0.0F, b);
        }

        float legAmount = b * legMotion;
        this.right_leg_front.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, -1.0F, 0.0F, legAmount, false);
        this.right_leg_back.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, 1.0F, 0.0F, legAmount, false);
        this.left_leg_mid.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, 0.0F, 0.0F, legAmount, false);
        this.left_leg_front.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, 1.0F, 0.0F, legAmount, true);
        this.left_leg_back.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, -1.0F, 0.0F, legAmount, true);
        this.right_leg_mid.rotateAngleY += buildingbridges$citadelValue(
                t, CLIMB_LEG_CYCLE_SPEED, CLIMB_LEG_CYCLE_DEGREE, 0.0F, 0.0F, legAmount, true);
    }

    /** "{@code rot()}" (ASTRA-FLIGHT-ANIM.md pseudocode): lerp the box's CURRENT rotation toward an
     *  absolute target, by {@code b}. */
    @Unique
    private static void buildingbridges$rot(AdvancedModelBox box, float targetX, float targetY, float targetZ, float b) {
        box.rotateAngleX = Mth.lerp(b, box.rotateAngleX, targetX);
        box.rotateAngleY = Mth.lerp(b, box.rotateAngleY, targetY);
        box.rotateAngleZ = Mth.lerp(b, box.rotateAngleZ, targetZ);
    }

    /** "{@code restDelta()}": lerp the box's CURRENT rotation toward its OWN rest rotation plus a
     *  supplied delta, by {@code b}. */
    @Unique
    private static void buildingbridges$restDelta(AdvancedModelBox box, float restX, float restY, float restZ,
            float deltaX, float deltaY, float deltaZ, float b) {
        buildingbridges$rot(box, restX + deltaX, restY + deltaY, restZ + deltaZ, b);
    }

    /** "{@code pos()}": lerp the box's CURRENT pivot toward an absolute target, by {@code b}. */
    @Unique
    private static void buildingbridges$pos(AdvancedModelBox box, float targetX, float targetY, float targetZ, float b) {
        box.rotationPointX = Mth.lerp(b, box.rotationPointX, targetX);
        box.rotationPointY = Mth.lerp(b, box.rotationPointY, targetY);
        box.rotationPointZ = Mth.lerp(b, box.rotationPointZ, targetZ);
    }

    /** The inferred Citadel {@code walk}/{@code flap}/{@code swing} value, reproduced in plain
     *  {@link Mth} math (plan instruction — no Citadel helper calls): {@code cos(t*speed + offset) *
     *  degree * amount + weight * amount}, negated if {@code invert}. */
    @Unique
    private static float buildingbridges$citadelValue(float t, float speed, float degree, float offset,
            float weight, float amount, boolean invert) {
        float value = Mth.cos(t * speed + offset) * degree * amount + weight * amount;
        return invert ? -value : value;
    }
}
