package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.BearHoneySnoutLayer;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDevourHoneyGoal;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Extends BearModel's texture selection so that bear_honey.png activates for
 * ANY item in buildingbridges:bear_honey_items — not just the honeycomb that
 * Naturalist's own getTextureResource already handles natively.
 *
 * Two conditions trigger the honey texture:
 *   1. IS_HONEYED synced flag is true (lingers ~30 s after eating any honey item).
 *   2. Bear is actively eating AND MAINHAND holds any bear_honey_items item
 *      (belt-and-suspenders for the one-tick sync lag on IS_HONEYED).
 *
 * Method target uses the full descriptor to unambiguously select the typed
 * getTextureResource(Bear) overload. Without the descriptor Mixin may resolve
 * the GeckoLib bridge getTextureResource(GeoAnimatable) instead, which is why
 * the overlay silently failed for honey_bottle (no native fallback exists for it).
 *
 * Priority: angry > sleeping > our honey check > Naturalist's native logic
 * (berries, sheared, normal).
 */
@Mixin(targets = "com.starfish_studios.naturalist.client.model.BearModel", remap = false)
public class NaturalistBearModelMixin {

    @SuppressWarnings("removal")
    private static final ResourceLocation HONEY_TEXTURE =
        new ResourceLocation("naturalist", "textures/entity/bear/bear_honey.png");

    @SuppressWarnings("removal")
    private static final ResourceLocation ANGRY_TEXTURE =
        new ResourceLocation("naturalist", "textures/entity/bear/bear_angry.png");

    /**
     * Per-entity blend alpha for the standoff rearing pose. 0 = fully in normal walk/idle;
     * 1 = fully in the rearing stance. Incremented/decremented every render frame so the
     * transition is smooth (~7 frames = ~0.35 s) rather than a hard snap.
     */
    private static final ConcurrentHashMap<Integer, Float>   BB_STANDOFF_BLEND = new ConcurrentHashMap<>();
    /**
     * Per-entity tickCount at which IS_SHAKING first became true (from the model's perspective).
     * The shake roll = ((tickCount - startTick) + partialTick) * 0.05, matching vanilla Wolf's
     * 0.05/tick advancement with frame-accurate lerp.
     */
    private static final ConcurrentHashMap<Integer, Integer> BB_SHAKE_START    = new ConcurrentHashMap<>();
    private static final float BLEND_STEP = 0.14f;
    private static final float RAD        = (float)(Math.PI / 180.0);

    @Inject(
        method = "getTextureResource(Lcom/starfish_studios/naturalist/common/entity/Bear;)Lnet/minecraft/resources/ResourceLocation;",
        at = @At("HEAD"), cancellable = true, remap = false
    )
    private void buildingbridges$honeyTexture(
            com.starfish_studios.naturalist.common.entity.Bear bear,
            CallbackInfoReturnable<ResourceLocation> cir) {

        // Sleeping takes unconditional priority — even an enraged bear that happens to
        // be sleeping should show the sleeping texture and pose, not the angry one.
        // Falling through (no cir.setReturnValue) lets the native method run from its start,
        // where it checks isAngry() first. For a sleeping bear isAngry() is typically false,
        // so it reaches its own isSleeping() branch and returns the sleep texture.
        if (bear.isSleeping()) return;

        // Enraged (temper LOCKED) bears always show the angry texture when awake.
        if (bear instanceof IBearTameCompanion enraged && enraged.buildingbridges$isTemperLocked()) {
            cir.setReturnValue(ANGRY_TEXTURE);
            return;
        }

        boolean honeyed     = (bear instanceof IBearTameCompanion tame) && tame.buildingbridges$isHoneyed();
        boolean eatingHoney = bear.isEating()
                && bear.getMainHandItem().is(NaturalistBearDevourHoneyGoal.BEAR_HONEY_ITEMS);

        // 3-tick grace period bridges the one-frame gap where the client sees eat=false
        // but IS_HONEYED=true hasn't arrived yet (handleEating calls eat(false) on its own tick).
        Long lastEatTick = BearHoneySnoutLayer.LAST_EAT_HONEY_TICK.get(bear.getId());
        boolean inGrace = !honeyed && !eatingHoney
                && lastEatTick != null && (bear.level().getGameTime() - lastEatTick) < BearHoneySnoutLayer.GRACE_TICKS;

        if (honeyed || eatingHoney || inGrace) {
            cir.setReturnValue(HONEY_TEXTURE);
        }
    }

    /**
     * Applies the bipedal "rearing up" fighting stance while a standoff is active.
     *
     * Runs at RETURN of setCustomAnimations — after GeckoLib's controllers AND after
     * Naturalist's own head-tracking code have both already set all bone values. Our
     * modifications therefore win unconditionally while alpha > 0.
     *
     * Coordinate convention (GeckoLib stores X and Y with sign negated from JSON):
     *   JSON -80° X on body (chest rises)  →  setRotX(+80f * RAD)
     *   JSON -110° X on arms (reach forward/up) →  setRotX(+110f * RAD)
     *   JSON -15° X on legs (forward lean)  →  setRotX(+15f * RAD)
     * Positions are direct (no negation).
     *
     * Head bones are intentionally left untouched so Naturalist's existing head-tracking
     * code continues to point the bear's face at its target — the bear naturally looks
     * DOWN at the opponent while its body is vertical.
     *
     * Bone hierarchy (from bear.geo.json):
     *   root → body  (pivot [0,16,-0.75]; front_legs/back_legs are siblings, not children)
     *   root → front_legs (pivot [0,0,0])  → left_arm [4.5,8.5,-6.5], right_arm [-4.5,8.5,-6.5]
     *   root → back_legs  (pivot [0,0,0])  → left_leg  [3.5,8.5, 8.5], right_leg [-3.5,8.5,8.5]
     */
    @Inject(
        method = "setCustomAnimations(Lcom/starfish_studios/naturalist/common/entity/Bear;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
        at = @At("RETURN"),
        remap = false
    )
    @SuppressWarnings("unchecked")
    private void buildingbridges$applyStandoffPose(
            com.starfish_studios.naturalist.common.entity.Bear bear,
            long uniqueId,
            AnimationState<com.starfish_studios.naturalist.common.entity.Bear> animationState,
            CallbackInfo ci) {

        if (animationState == null) return;
        if (!(bear instanceof IBearTameCompanion tame)) return;

        // Rearing pose requires an active standoff duo — never show on a sleeping or eating bear.
        // isEating() guard: the force-eat recovery in aiStep can trigger eating mid-standoff or
        // immediately after one ends; without this guard the eating and rearing animations mix.
        // Eating gets an INSTANT exit (no blend decay) to eliminate any rearing+eating overlap.
        // All other conditions (standoff ended, bear sleeping) use the normal gradual decay so the
        // two clearly-visible bears (at 2.5 block grapple distance) smoothly lower from rearing.
        boolean inStandoff = tame.buildingbridges$isStandoff() && !bear.isSleeping() && !bear.isEating();
        int  id    = bear.getId();
        float alpha = BB_STANDOFF_BLEND.getOrDefault(id, 0f);

        if (inStandoff) {
            alpha = Math.min(1f, alpha + BLEND_STEP);
        } else if (bear.isEating()) {
            BB_STANDOFF_BLEND.remove(id);
            return;
        } else {
            alpha = Math.max(0f, alpha - BLEND_STEP);
            if (alpha <= 0f) { BB_STANDOFF_BLEND.remove(id); return; }
        }
        BB_STANDOFF_BLEND.put(id, alpha);

        // Arm-grapple oscillation: alternating reach, ≈1.6 s cycle (20 Hz tick count).
        float sinArm  = (float)Math.sin(bear.tickCount * 0.20);

        // ---- Rearing-pose targets (at full alpha=1) ----
        // body: nearly vertical (-80° JSON X) + raised 8 units off the floor to prevent
        // the rear of the body geometry clipping into the ground.
        // Body Y is explicitly lerped to 0 — Naturalist's GeckoLib attack controller writes
        // Y-rotation keyframes onto the body bone every frame.  Without overriding them here,
        // those keyframes spin the rearing bear in place.  We zero them out so world-space
        // facing is driven entirely by the entity's yBodyRot (hard-set by the goal each tick).
        float tBodyRX  =  80f * RAD;
        float tBodyRY  =  0f;
        float tBodyPY  =  8f;                   // raise body geometry 0.5 blocks above ground

        // front_legs group: raise the whole arm assembly +12 units and push +2 forward
        float tFLPosY = 12f;
        float tFLPosZ = -2f;  // -Z = toward opponent

        // Individual arm rotations: alternating reach (opposite phase on left/right)
        float tLArmRX = (110f + 12f * sinArm) * RAD;
        float tLArmRY =  8f * RAD;   // stored +8 = JSON -8° = inward toward midline
        float tRArmRX = (110f - 12f * sinArm) * RAD;
        float tRArmRY = -8f * RAD;   // stored -8 = JSON +8° = inward for right arm

        // back_legs group: shift hind legs forward under the reared center of mass
        float tBLPosZ = -6f;

        // Individual hind-leg slight forward lean (supports the upright body)
        float tLegRX = 15f * RAD;

        // ---- Fetch bones (AnimationProcessor caches them; getBone is O(1)) ----
        var proc = ((GeoModel<com.starfish_studios.naturalist.common.entity.Bear>)(Object) this)
                       .getAnimationProcessor();

        CoreGeoBone body       = proc.getBone("body");
        CoreGeoBone frontLegs  = proc.getBone("front_legs");
        CoreGeoBone leftArm    = proc.getBone("left_arm");
        CoreGeoBone rightArm   = proc.getBone("right_arm");
        CoreGeoBone backLegs   = proc.getBone("back_legs");
        CoreGeoBone leftLeg    = proc.getBone("left_leg");
        CoreGeoBone rightLeg   = proc.getBone("right_leg");

        if (body == null || frontLegs == null || leftArm == null || rightArm == null
                || backLegs == null || leftLeg == null || rightLeg == null) return;

        // Lerp: current_controller_value → rearing target, weighted by alpha.
        // At alpha=1 the target wins entirely; at alpha<1 the walk/idle blends through.
        body.setRotX(body.getRotX() + (tBodyRX - body.getRotX()) * alpha);
        body.setRotY(body.getRotY() + (tBodyRY - body.getRotY()) * alpha); // zero-out controller Y spin
        body.setPosY(body.getPosY() + (tBodyPY  - body.getPosY()) * alpha);

        frontLegs.setPosY(frontLegs.getPosY() + (tFLPosY - frontLegs.getPosY()) * alpha);
        frontLegs.setPosZ(frontLegs.getPosZ() + (tFLPosZ - frontLegs.getPosZ()) * alpha);

        leftArm.setRotX(leftArm.getRotX()   + (tLArmRX - leftArm.getRotX())  * alpha);
        leftArm.setRotY(leftArm.getRotY()   + (tLArmRY - leftArm.getRotY())  * alpha);
        rightArm.setRotX(rightArm.getRotX() + (tRArmRX - rightArm.getRotX()) * alpha);
        rightArm.setRotY(rightArm.getRotY() + (tRArmRY - rightArm.getRotY()) * alpha);

        backLegs.setPosZ(backLegs.getPosZ() + (tBLPosZ - backLegs.getPosZ()) * alpha);

        leftLeg.setRotX(leftLeg.getRotX()   + (tLegRX - leftLeg.getRotX())   * alpha);
        rightLeg.setRotX(rightLeg.getRotX() + (tLegRX - rightLeg.getRotX())  * alpha);
    }

    /**
     * Applies the post-water body shake (vanilla Wolf-style) to the bear model.
     *
     * Runs at RETURN of setCustomAnimations — after GeckoLib controllers AND after the standoff
     * inject, so it wins over everything while active.  The roll is added (not lerped) on top
     * of whatever the normal animation set, which means the bear still walks/paddles while
     * shaking but its body oscillates side-to-side.
     *
     * Shake is suppressed while the bear is in a standoff (upright rearing posture + sideways
     * oscillation looks unnatural).
     *
     * Formula mirrors vanilla Wolf: {@code sin(f·π) · sin(f·π·11) · 0.15·π} where f sweeps
     * 0→1 over 36 of the 40-tick animation (f = clamp((shakeT + offset) / 1.8, 0, 1)).
     * The double-sine creates a rapid oscillation (5.5 full cycles) with a smooth envelope
     * that fades in and out at either end.  Max amplitude ≈ 0.47 rad (~27°).
     *
     * Bones: body (main roll) + head_rot (head amplified to same phase = big visible head toss).
     */
    @Inject(
        method = "setCustomAnimations(Lcom/starfish_studios/naturalist/common/entity/Bear;JLsoftware/bernie/geckolib/core/animation/AnimationState;)V",
        at = @At("RETURN"),
        remap = false
    )
    @SuppressWarnings("unchecked")
    private <E extends com.starfish_studios.naturalist.common.entity.Bear> void buildingbridges$applyShakePose(
            E bear,
            long uniqueId,
            software.bernie.geckolib.core.animation.AnimationState<E> animationState,
            CallbackInfo ci) {
        if (animationState == null) return;
        if (!(bear instanceof IBearTameCompanion tame)) return;
        if (!tame.buildingbridges$isShaking()) {
            BB_SHAKE_START.remove(bear.getId());
            return;
        }
        // Don't shake while rearing in a standoff — the upright + sideways combo looks wrong.
        if (tame.buildingbridges$isStandoff()) return;

        // Record the bear's tickCount on the first render frame this entity is shaking.
        // putIfAbsent returns the old value if already present, or null if we just inserted.
        Integer startTick = BB_SHAKE_START.putIfAbsent(bear.getId(), bear.tickCount);
        if (startTick == null) startTick = bear.tickCount;

        // shakeT sweeps from 0 at the first render frame to ≈2 after 40 ticks.
        // partialTick provides sub-tick interpolation for smooth 60fps+ rotation.
        float shakeT = ((bear.tickCount - startTick) + animationState.getPartialTick()) * 0.05F;
        if (shakeT > 2.0F) return; // animation complete; will be cleared by server next tick

        var proc = ((software.bernie.geckolib.model.GeoModel<com.starfish_studios.naturalist.common.entity.Bear>)(Object) this)
                       .getAnimationProcessor();

        CoreGeoBone body    = proc.getBone("body");
        CoreGeoBone headRot = proc.getBone("head_rot");

        float bodyRoll = buildingbridges$bearShakeRoll(shakeT, 0F);
        float headRoll = buildingbridges$bearShakeRoll(shakeT, 0.08F); // head slightly ahead in phase

        if (body    != null) body.setRotZ(body.getRotZ()       + bodyRoll);
        if (headRot != null) headRot.setRotZ(headRot.getRotZ() + headRoll);
    }

    /**
     * Vanilla Wolf body-roll formula.  {@code shakeT} = (elapsed + partialTick) × 0.05.
     * {@code offset} phase-shifts the wave so body parts ripple sequentially.
     */
    private static float buildingbridges$bearShakeRoll(float shakeT, float offset) {
        float f = Mth.clamp((shakeT + offset) / 1.8F, 0F, 1F);
        return Mth.sin(f * (float) Math.PI)
             * Mth.sin(f * (float) Math.PI * 11F)
             * 0.15F * (float) Math.PI;
    }
}
