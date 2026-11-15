package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.client.sleep.NatSleepAnimations;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorSwimAnim;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * Adds two procedural poses to Naturalist's GeckoLib {@code AlligatorModel}, ported from Alex's
 * Mobs' Crocodile (a Citadel/vanilla-Java model) at the user's request. Direct source read of
 * Crocodile's own model confirmed: mouth-open there is driven by grabProgress during a bite and
 * separately by baskProgress during an idle sunning pose — never during ordinary swim
 * locomotion. Leg-tuck is the true swim-locomotion pose (Crocodile's swimProgress float).
 *
 * <p><b>Absolute pose, not additive (2nd revision).</b> The first revision of this mixin added its
 * tuck on top of whatever GeckoLib's AnimationController already wrote that frame. Direct read of
 * {@code alligator.rp_anim.json}'s own "swim" clip revealed that clip sets left_arm/right_arm to a
 * flat, non-oscillating +90 deg X and left_leg/right_leg to +67.5 deg X for its *entire* duration
 * (no paddle-stroke keyframing at all) — so additive stacking wasn't just wrong at a stroke peak,
 * it was wrong constantly whenever the SWIM clip was the active controller (90+60=150 deg,
 * confirmed live in-game as legs "rotating forward" past vertical). Worse, whenever GeckoLib's own
 * `predicate()` picked IDLE instead (it requires `horizontalDistanceSqr() > 1e-6`, which is false
 * while merely drifting/settled in water), the additive tuck started from IDLE's ~0 deg baseline
 * instead of the swim clip's 90/67.5 — producing a legs-vs-body mismatch confirmed live in-game
 * (legs left hanging near their standing rest pose while the body/tail read as mid-swim).
 *
 * <p>Fix: this mixin is now the sole, absolute authority for these four bones whenever swim
 * progress is nonzero — it does not read or add to whatever GeckoLib wrote, mirroring Crocodile's
 * own architecture ({@code ModelCrocodile}'s {@code progressRotationPrev} sets an absolute target
 * scaled by its own progress float, never additive onto a separately-selected baked clip). This
 * makes the pose fully deterministic from {@code swimProgress} alone, independent of which
 * AnimationController clip GeckoLib happens to be blending that tick.
 *
 * Bone hierarchy reference (alligator.geo.json): {@code snout -> lower_jaw} (mouth hinge);
 * {@code legs} is a purely organizational parent bone touched by zero existing animation clips
 * (idle/walk/swim/bite all rotate left_arm/right_arm/left_leg/right_leg directly) — left alone
 * here too, matching that convention.
 *
 * <p><b>Sign flip (3rd revision).</b> Even with the absolute-pose fix above using the swim clip's
 * own literal +90/+67.5 deg numbers, the legs still tucked the wrong way in-game (confirmed by the
 * user against a live screenshot). Likely cause: GeckoLib negates the X-axis component when it
 * parses a Bedrock-format {@code "rotation": [x, y, z]} array into a {@code CoreGeoBone} (a known
 * Bedrock/Java handedness mismatch for the X/Y axes) — so the clip's on-*screen* result for "+90"
 * is actually a *negative* {@code CoreGeoBone.getRotX()} once GeckoLib's own controller applies it,
 * and copying the JSON's raw "+90" literal into a direct {@code setRotX} call (which is NOT run
 * through that same parse step) produces the mirror image of what the clip itself renders. Fixed
 * by negating the constants below; this is a deliberate flip, not a typo — see
 * {@code ARM_SWIM_ROT_RAD}/{@code LEG_SWIM_ROT_RAD}.
 *
 * lower_jaw's own "bite" clip keyframes +67.5 deg X (open) down to 0 deg (closed) — left as a
 * positive absolute rotX for basking's mouth-open pose; only the leg/arm swim-tuck was reported
 * as backwards, so only that sign was flipped.
 */
@Mixin(targets = "com.starfish_studios.naturalist.client.model.AlligatorModel", remap = false)
public class NaturalistAlligatorModelAnimationMixin {

    /** Negated vs. the clip's own literal +90 deg — see class javadoc "Sign flip" note. */
    private static final float ARM_SWIM_ROT_RAD = -(Mth.DEG_TO_RAD * 90F);
    /** Negated vs. the clip's own literal +67.5 deg — see class javadoc "Sign flip" note. */
    private static final float LEG_SWIM_ROT_RAD = -(Mth.DEG_TO_RAD * 67.5F);
    /** Small left/right differentiation so the tuck doesn't read as perfectly symmetric/robotic. */
    private static final float LEG_TUCK_Z_SPLIT_RAD = Mth.DEG_TO_RAD * 10F;
    /** Conservative vs. Crocodile's literal 60 deg. */
    private static final float MOUTH_OPEN_RAD = Mth.DEG_TO_RAD * 35F;

    // Basking pose (2nd revision) — the original version only opened the jaw, which read as the
    // alligator standing normally with its mouth ajar rather than "sitting on the shoreline,
    // stationary" the way Crocodile's own basking pose reads (it settles body/legs down, splays
    // the limbs, and tilts the head back — ModelCrocodile.setupAnim's baskProgress block). All
    // absolute sets, not additive — basking never overlaps the swim pose above (mutually exclusive
    // by definition: basking requires being out of water) so there's no baked-clip value to fight.
    /** Tilts the head/snout up and back into a relaxed "sunning" angle, overriding look-tracking. */
    private static final float BASK_HEAD_TILT_RAD = Mth.DEG_TO_RAD * -25F;
    /** Settles the whole legs/arms bone group down toward the ground (model-space units). */
    private static final float BASK_LEGS_DROP = -1.5F;
    /** Outward splay on each limb so they read as sprawled rather than standing. */
    private static final float BASK_LIMB_SPLAY_RAD = Mth.DEG_TO_RAD * 20F;

    @Inject(
        method = "setCustomAnimations(Lcom/starfish_studios/naturalist/common/entity/Alligator;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
        at = @At("TAIL"),
        remap = false
    )
    @SuppressWarnings("unchecked")
    private void buildingbridges$applySwimAndBaskPose(
            Alligator entity,
            long instanceId,
            AnimationState<Alligator> animationState,
            CallbackInfo ci) {

        if (animationState == null) return;
        if (!(entity instanceof IAlligatorSwimAnim anim)) return;

        // Scale differences on baby geometry (see native head scale handling above in this same
        // method) could make an adult-tuned pose look wrong on a cub-sized model; skip for babies.
        if (entity.isBaby()) return;

        // Wave 3b/3c sleep: while a BB sleep clip (lie down / sleep / get up) plays, the clip owns the limbs, head and
        // jaw. Both procedural overrides below are absolute writes and would undo it (the swim tuck fires in shallow
        // water, where the alligator may sleep).
        if (NatSleepAnimations.bbClipActive(NatSleepAnimations.ALLIGATOR_BB, entity, instanceId)) return;

        float swim = anim.buildingbridges$getSwimProgress();
        boolean basking = anim.buildingbridges$isBasking();

        // The mixin class itself doesn't extend GeoModel<Alligator>, so getAnimationProcessor()
        // (inherited on the real merged AlligatorModel) isn't visible to javac without this cast —
        // same pattern already used by NaturalistBearModelMixin / NaturalistBearScavengeModelMixin.
        GeoModel<Alligator> model = (GeoModel<Alligator>) (Object) this;

        if (swim > 0F) {
            CoreGeoBone leftArm = model.getAnimationProcessor().getBone("left_arm");
            CoreGeoBone rightArm = model.getAnimationProcessor().getBone("right_arm");
            CoreGeoBone leftLeg = model.getAnimationProcessor().getBone("left_leg");
            CoreGeoBone rightLeg = model.getAnimationProcessor().getBone("right_leg");

            float armX = swim * ARM_SWIM_ROT_RAD;
            float legX = swim * LEG_SWIM_ROT_RAD;
            float zSplit = swim * LEG_TUCK_Z_SPLIT_RAD;

            leftArm.setRotX(armX);
            leftArm.setRotZ(zSplit);

            rightArm.setRotX(armX);
            rightArm.setRotZ(-zSplit);

            leftLeg.setRotX(legX);
            leftLeg.setRotZ(zSplit);

            rightLeg.setRotX(legX);
            rightLeg.setRotZ(-zSplit);
        }

        if (basking) {
            CoreGeoBone lowerJaw = model.getAnimationProcessor().getBone("lower_jaw");
            lowerJaw.setRotX(MOUTH_OPEN_RAD);

            CoreGeoBone head = model.getAnimationProcessor().getBone("head");
            head.setRotX(BASK_HEAD_TILT_RAD);

            CoreGeoBone legs = model.getAnimationProcessor().getBone("legs");
            legs.setPosY(BASK_LEGS_DROP);

            CoreGeoBone leftArm = model.getAnimationProcessor().getBone("left_arm");
            CoreGeoBone rightArm = model.getAnimationProcessor().getBone("right_arm");
            CoreGeoBone leftLeg = model.getAnimationProcessor().getBone("left_leg");
            CoreGeoBone rightLeg = model.getAnimationProcessor().getBone("right_leg");
            leftArm.setRotZ(BASK_LIMB_SPLAY_RAD);
            rightArm.setRotZ(-BASK_LIMB_SPLAY_RAD);
            leftLeg.setRotZ(BASK_LIMB_SPLAY_RAD);
            rightLeg.setRotZ(-BASK_LIMB_SPLAY_RAD);
        }
    }
}
