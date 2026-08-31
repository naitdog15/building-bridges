package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.client.model.ModelRhinoceros;
import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sleep pose for the AM Rhinoceros.
 *
 * <p>AM's rhino is a <b>Citadel</b> {@code AdvancedEntityModel} (not GeckoLib), so there is no
 * sleep <i>animation</i> to play — the pose is applied by hand to the {@code AdvancedModelBox}
 * bones at the {@code setupAnim} TAIL (after AM's own walk/bob/idle posing and after
 * {@code resetToDefaultPose()} inside {@code animate()}, so it wins). Same "pose-by-hand in the
 * model" pattern this codebase uses for the bear cub.
 *
 * <p>Two sleep styles, chosen 50/50 by {@code AMRhinocerosSleepGoal} and read from the synced
 * {@link IRhinocerosBridge#buildingbridges$isSleepStanding()} flag:
 *
 * <ul>
 *   <li><b>Standing doze</b> — the model is left completely untouched (rhinos genuinely doze on
 *       their feet). The only cue is the closed-eye texture. This branch does nothing.</li>
 *   <li><b>Lying / resting</b> — belly rested flat on the ground. The rhino stays upright (no
 *       roll); the whole rig is dropped so the belly's underside meets ground level, the front
 *       legs are laid out flat forward, the hind legs are folded forward and splayed outward so
 *       they tuck in beside the belly (rather than sprawling straight out behind), and the head
 *       is laid down to the ground too. Reads as a rhino settled down with its legs drawn in.</li>
 * </ul>
 *
 * <p><b>All values here are purely cosmetic and tunable at a client</b> — none affect the
 * (server-side) sleep behaviour. Geometry basis (ModelRhinoceros box layout): feet rest at
 * root-y 24 (= ground); the belly (body box) underside is at root-y 15, i.e. ~9px above the
 * feet — so {@link #BB$LOWER} drops the rig 9px to sit the belly on the ground. Leg-flatten
 * angles are body-relative (negative X swings a leg toward the head), so both leg pairs lay
 * forward; the hind pair additionally splays outward about Y ({@link #BB$HIND_SPLAY}) so it
 * tucks in beside the belly rather than hiding directly under it.
 */
@Mixin(value = ModelRhinoceros.class, remap = false)
public abstract class ModelRhinocerosSleepMixin {

    // ── Lying-flat pose (belly on ground; tune for looks) ────────────────────────
    /** Drop the whole rig so the belly underside (~9px above the feet) meets ground level (+Y is down). */
    @Unique private static final float BB$LOWER      = 9.0F;
    /** Front legs laid out flat, forward (−90° = horizontal toward the head). */
    @Unique private static final float BB$FRONT_FLAT = (float) Math.toRadians(-90.0);
    /** Hind legs folded flat FORWARD too (−90°), so they tuck under/beside the belly instead
     *  of sprawling straight out behind the rhino. */
    @Unique private static final float BB$HIND_FOLD  = (float) Math.toRadians(-90.0);
    /** …then splayed outward about Y so each hind foot rests beside the belly (the resting-
     *  quadruped "frog-leg" tuck) rather than hiding straight underneath it. Left leg gets
     *  −this, right leg +this — flip the sign pair if they ever splay inward and cross. */
    @Unique private static final float BB$HIND_SPLAY = (float) Math.toRadians(30.0);
    /** Head laid down so the snout rests near ground / belly-bottom level (absolute pitch). */
    @Unique private static final float BB$HEAD_DOWN  = (float) Math.toRadians(62.0);

    @Shadow @Final private AdvancedModelBox root;
    @Shadow @Final private AdvancedModelBox head;
    @Shadow @Final private AdvancedModelBox leftLeg;   // hind (child of body)
    @Shadow @Final private AdvancedModelBox rightLeg;  // hind (child of body)
    @Shadow @Final private AdvancedModelBox leftArm;   // front (child of chest)
    @Shadow @Final private AdvancedModelBox rightArm;  // front (child of chest)

    @Inject(
        method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityRhinoceros;FFFFF)V",
        at = @At("TAIL"),
        remap = false)
    private void bb$sleepPose(EntityRhinoceros rhino, float limbSwing, float limbSwingAmount,
                              float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(rhino instanceof IRhinocerosBridge bridge) || !bridge.buildingbridges$isSleeping()) return;

        // Standing doze: closed-eye texture only, model stays upright — leave it entirely alone.
        if (bridge.buildingbridges$isSleepStanding()) return;

        // Lying flat, belly on the ground: drop the rig so the belly underside meets the ground,
        // lay the four legs out flat (level with the belly bottom), and lay the head down.
        root.setRotationPoint(
                root.defaultPositionX,
                root.defaultPositionY + BB$LOWER,
                root.defaultPositionZ);
        leftArm.rotateAngleX  = BB$FRONT_FLAT;
        rightArm.rotateAngleX = BB$FRONT_FLAT;
        // Hind legs: fold forward flat (like the front pair) and splay outward, so they tuck in
        // beside the belly instead of sprawling straight out behind. (X folds forward; Y — applied
        // after X — then swings the now-forward leg out to its own side, keeping it flat.)
        leftLeg.rotateAngleX  = BB$HIND_FOLD;
        leftLeg.rotateAngleY  = -BB$HIND_SPLAY;   // left (+X) foot swings out to +X
        rightLeg.rotateAngleX = BB$HIND_FOLD;
        rightLeg.rotateAngleY =  BB$HIND_SPLAY;   // right (−X) foot swings out to −X
        head.rotateAngleX = BB$HEAD_DOWN;
    }
}
