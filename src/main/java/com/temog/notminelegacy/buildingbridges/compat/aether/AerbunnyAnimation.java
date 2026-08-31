package com.temog.notminelegacy.buildingbridges.compat.aether;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.animation.AnimationChannel.Interpolations;

/**
 * Keyframe animations for BetterAerbunnyModel.
 *
 * HOP and IDLE_HEAD_TILT are ported directly from NAS RabbitAnimation (same body tilt
 * of -0.3927 rad), with a "cloud" channel layered on top for the Aether puff piece.
 * AIR_PUFF fires when the Aerobunny uses its aerial jump ability (puffiness > 0).
 */
public class AerbunnyAnimation {

    // -------------------------------------------------------------------------
    // HOP  (1.1 s, looping) — higher + jellyfish float descent
    //   Physics: AerbunnyPhysicsMixin gives 1.4× jump height and 0.62× gravity
    //   on descent so the actual arc fills the full 1.1 s loop.
    //   Animation: body Y arc (quick rise, slow float), cloud jellyfish pulse,
    //   torso squash-and-stretch, legs gradually extend from kick to landing.
    // -------------------------------------------------------------------------
    public static final AnimationDefinition HOP = AnimationDefinition.Builder.withLength(1.1F).looping()
        // Body tilts nose-up at launch, slowly levels during float, dips on landing
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(4.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.2917F, KeyframeAnimations.degreeVec(32.5F,  0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.4167F, KeyframeAnimations.degreeVec(35.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.65F,   KeyframeAnimations.degreeVec(22.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.85F,   KeyframeAnimations.degreeVec(10.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(2.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.05F,   KeyframeAnimations.degreeVec(-4.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Jellyfish Y arc: body snaps up on push-off, drifts down very slowly
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,   KeyframeAnimations.posVec(0.0F,  0.0F,  0.0F), Interpolations.LINEAR),
            new Keyframe(0.2F,   KeyframeAnimations.posVec(0.0F, -2.5F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.3F,   KeyframeAnimations.posVec(0.0F, -4.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.75F,  KeyframeAnimations.posVec(0.0F, -2.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,  KeyframeAnimations.posVec(0.0F, -0.5F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,   KeyframeAnimations.posVec(0.0F,  0.0F,  0.0F), Interpolations.LINEAR)
        ))
        // Backlegs: hard kick, hang loosely in float, extend to plant on landing
        .addAnimation("backlegs", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.degreeVec(125.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.2917F, KeyframeAnimations.degreeVec(125.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(120.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.4583F, KeyframeAnimations.degreeVec(95.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.6F,    KeyframeAnimations.degreeVec(55.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.8F,    KeyframeAnimations.degreeVec(22.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,   KeyframeAnimations.degreeVec(5.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("backlegs", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Frontlegs: reach forward at launch, hold through float, plant for landing
        .addAnimation("frontlegs", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(-0.17F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(-0.17F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(25.25F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.2917F, KeyframeAnimations.degreeVec(-65.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.4583F, KeyframeAnimations.degreeVec(-67.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.7F,    KeyframeAnimations.degreeVec(-45.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.85F,   KeyframeAnimations.degreeVec(-60.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,   KeyframeAnimations.degreeVec(-67.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.05F,   KeyframeAnimations.degreeVec(-1.25F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("frontlegs", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F,  0.0F),  Interpolations.LINEAR),
            new Keyframe(0.125F,  KeyframeAnimations.posVec(0.0F, 0.0F,  0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.3333F, KeyframeAnimations.posVec(0.0F, 0.5F,  0.6F),  Interpolations.CATMULLROM),
            new Keyframe(0.4167F, KeyframeAnimations.posVec(0.0F, 0.9F,  0.4F),  Interpolations.CATMULLROM),
            new Keyframe(0.7F,    KeyframeAnimations.posVec(0.0F, 0.5F,  0.25F), Interpolations.CATMULLROM),
            new Keyframe(0.9F,    KeyframeAnimations.posVec(0.0F, 0.7F,  0.35F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.posVec(0.0F, 0.0F,  0.0F),  Interpolations.LINEAR)
        ))
        .addAnimation("right_front_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.CATMULLROM),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, -17.5F),   Interpolations.CATMULLROM),
            new Keyframe(0.5F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, -17.5F),   Interpolations.CATMULLROM),
            new Keyframe(0.5833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, -2.0F),    Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.CATMULLROM)
        ))
        .addAnimation("right_front_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("left_front_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 20.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.5F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 20.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.5833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 2.0F),   Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM)
        ))
        .addAnimation("left_front_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Ears: flap back hard on launch, gradually drift forward during float
        .addAnimation("left_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,    0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(2.5F,    0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(-48.5F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.5417F, KeyframeAnimations.degreeVec(-41.24F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.7F,    KeyframeAnimations.degreeVec(-25.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.9F,    KeyframeAnimations.degreeVec(-10.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,    0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("left_ear", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(-0.025F, 0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.2083F, KeyframeAnimations.posVec(-0.025F, -0.2F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.posVec(-0.02F,  -0.3F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.posVec(-0.025F, 0.0F,  0.0F), Interpolations.CATMULLROM)
        ))
        .addAnimation("right_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,    0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(7.5F,    0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(-31.5F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.5F,    KeyframeAnimations.degreeVec(-35.33F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.7F,    KeyframeAnimations.degreeVec(-20.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.9F,    KeyframeAnimations.degreeVec(-8.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,    0.0F, 0.0F), Interpolations.CATMULLROM)
        ))
        .addAnimation("right_ear", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.025F, 0.0F,   0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.2083F, KeyframeAnimations.posVec(0.025F, -0.3F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.posVec(0.02F,  -0.23F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.posVec(0.025F, 0.0F,   0.0F), Interpolations.CATMULLROM)
        ))
        // Hind legs: kick, then hang loosely, then extend ready for landing
        .addAnimation("right_hind_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,  -2.5F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.degreeVec(0.0F,  -2.5F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(47.5F, 0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.4167F, KeyframeAnimations.degreeVec(47.5F, 0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.6F,    KeyframeAnimations.degreeVec(28.0F, 0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.8F,    KeyframeAnimations.degreeVec(12.0F, 0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,   KeyframeAnimations.degreeVec(3.0F,  0.0F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,  -2.5F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("right_hind_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("left_hind_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,  0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.degreeVec(0.0F,  0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(47.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.4167F, KeyframeAnimations.degreeVec(47.5F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.6F,    KeyframeAnimations.degreeVec(28.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.8F,    KeyframeAnimations.degreeVec(12.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,   KeyframeAnimations.degreeVec(3.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,  0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("left_hind_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Tail: wag on launch, gentle sway during float
        .addAnimation("tail", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.125F,  KeyframeAnimations.degreeVec(-25.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(15.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(27.5F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.65F,   KeyframeAnimations.degreeVec(18.0F,  0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.9F,    KeyframeAnimations.degreeVec(8.0F,   0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.degreeVec(0.0F,   0.0F, 0.0F), Interpolations.CATMULLROM)
        ))
        .addAnimation("tail", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.1F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Cloud: trails up at peak, jellyfish contract/expand during float descent
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,   KeyframeAnimations.posVec(0.0F,  0.0F,  0.0F), Interpolations.LINEAR),
            new Keyframe(0.125F, KeyframeAnimations.posVec(0.0F,  0.0F,  0.0F), Interpolations.LINEAR),
            new Keyframe(0.35F,  KeyframeAnimations.posVec(0.0F, -0.5F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.65F,  KeyframeAnimations.posVec(0.0F, -0.35F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.9F,   KeyframeAnimations.posVec(0.0F, -0.1F,  0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,   KeyframeAnimations.posVec(0.0F,  0.0F,  0.0F), Interpolations.CATMULLROM)
        ))
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F,   KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR),
            new Keyframe(0.35F,  KeyframeAnimations.scaleVec(1.1F,  1.1F,  1.1F),  Interpolations.CATMULLROM),
            new Keyframe(0.55F,  KeyframeAnimations.scaleVec(0.88F, 1.15F, 0.88F), Interpolations.CATMULLROM),
            new Keyframe(0.7F,   KeyframeAnimations.scaleVec(1.10F, 0.92F, 1.10F), Interpolations.CATMULLROM),
            new Keyframe(0.85F,  KeyframeAnimations.scaleVec(0.94F, 1.07F, 0.94F), Interpolations.CATMULLROM),
            new Keyframe(1.0F,   KeyframeAnimations.scaleVec(1.03F, 0.97F, 1.03F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,   KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR)
        ))
        // Torso squash-and-stretch: puff on launch, stretch in air, pulse during float, squash on landing
        .addAnimation("torso", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F,    KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR),
            new Keyframe(0.075F,  KeyframeAnimations.scaleVec(1.12F, 1.12F, 1.12F), Interpolations.CATMULLROM),
            new Keyframe(0.2083F, KeyframeAnimations.scaleVec(1.12F, 0.88F, 1.12F), Interpolations.CATMULLROM),
            new Keyframe(0.3333F, KeyframeAnimations.scaleVec(0.92F, 1.10F, 0.92F), Interpolations.CATMULLROM),
            new Keyframe(0.5F,    KeyframeAnimations.scaleVec(0.95F, 1.06F, 0.95F), Interpolations.CATMULLROM),
            new Keyframe(0.7F,    KeyframeAnimations.scaleVec(0.96F, 1.04F, 0.96F), Interpolations.CATMULLROM),
            new Keyframe(0.85F,   KeyframeAnimations.scaleVec(1.06F, 0.94F, 1.06F), Interpolations.CATMULLROM),
            new Keyframe(0.95F,   KeyframeAnimations.scaleVec(1.08F, 0.92F, 1.08F), Interpolations.CATMULLROM),
            new Keyframe(1.05F,   KeyframeAnimations.scaleVec(1.02F, 0.98F, 1.02F), Interpolations.CATMULLROM),
            new Keyframe(1.1F,    KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR)
        ))
        .build();

    // -------------------------------------------------------------------------
    // IDLE_HEAD_TILT  (4.0 s) — ported from NAS RabbitAnimation.IDLE_HEAD_TILT
    //   with slow floating cloud breath layered on top.
    // -------------------------------------------------------------------------
    public static final AnimationDefinition IDLE_HEAD_TILT = AnimationDefinition.Builder.withLength(4.0F)
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.degreeVec(-62.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(-57.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.degreeVec(-57.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.875F,  KeyframeAnimations.degreeVec(-57.0F, 12.0F, 2.0F),  Interpolations.LINEAR),
            new Keyframe(0.9583F, KeyframeAnimations.degreeVec(-57.0F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(1.5417F, KeyframeAnimations.degreeVec(-57.0F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(1.7083F, KeyframeAnimations.degreeVec(-56.5F, -16.0F, -3.0F),Interpolations.LINEAR),
            new Keyframe(1.7917F, KeyframeAnimations.degreeVec(-57.0F, -7.5F, -1.5F), Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.degreeVec(-57.0F, -7.5F, -1.5F), Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.degreeVec(-57.0F, 11.0F, 2.0F),  Interpolations.LINEAR),
            new Keyframe(2.7917F, KeyframeAnimations.degreeVec(-57.0F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(2.9583F, KeyframeAnimations.degreeVec(-57.0F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(3.1667F, KeyframeAnimations.degreeVec(-57.0F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(3.25F,   KeyframeAnimations.degreeVec(-57.5F, 5.0F, 1.0F),   Interpolations.LINEAR),
            new Keyframe(3.4583F, KeyframeAnimations.degreeVec(-60.0F, 5.0F, 0.5F),   Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.degreeVec(-60.0F, 5.0F, 0.5F),   Interpolations.LINEAR),
            new Keyframe(3.6667F, KeyframeAnimations.degreeVec(-39.5F, 3.5F, 0.5F),   Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(10.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR)
        ))
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, 0.7F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F,    KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F), Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F), Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F), Interpolations.LINEAR)
        ))
        .addAnimation("tail", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(0.0833F, KeyframeAnimations.degreeVec(33.0F, 0.0F, 0.0F),       Interpolations.CATMULLROM),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(54.5F, 0.0F, 0.0F),       Interpolations.CATMULLROM),
            new Keyframe(0.2917F, KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.CATMULLROM),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(0.8333F, KeyframeAnimations.degreeVec(55.0F, -3.5F, -19.5F),    Interpolations.CATMULLROM),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(55.0F, -6.0F, 7.5F),      Interpolations.CATMULLROM),
            new Keyframe(1.0417F, KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(1.5417F, KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(1.625F,  KeyframeAnimations.degreeVec(55.0F, 2.5F, 12.5F),      Interpolations.CATMULLROM),
            new Keyframe(1.7083F, KeyframeAnimations.degreeVec(55.0F, 4.5F, 25.5F),      Interpolations.CATMULLROM),
            new Keyframe(1.7917F, KeyframeAnimations.degreeVec(55.0F, 19.5F, -16.0F),    Interpolations.CATMULLROM),
            new Keyframe(1.875F,  KeyframeAnimations.degreeVec(55.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.degreeVec(54.5F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.degreeVec(54.5F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(-46.0F, 0.0F, 0.0F),      Interpolations.CATMULLROM),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),        Interpolations.CATMULLROM)
        ))
        .addAnimation("tail", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.5417F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("head", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.degreeVec(54.5F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(40.0F, 20.5F, -11.0F),  Interpolations.CATMULLROM),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(39.5F, 11.5F, -6.0F),   Interpolations.CATMULLROM),
            new Keyframe(1.2917F, KeyframeAnimations.degreeVec(39.3F, 11.5F, -6.0F),   Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.degreeVec(39.5F, 11.5F, -6.0F),   Interpolations.LINEAR),
            new Keyframe(1.9167F, KeyframeAnimations.degreeVec(36.0F, -28.5F, 16.5F),  Interpolations.LINEAR),
            new Keyframe(2.0F,    KeyframeAnimations.degreeVec(38.0F, -18.5F, 10.0F),  Interpolations.LINEAR),
            new Keyframe(2.625F,  KeyframeAnimations.degreeVec(38.0F, -18.5F, 10.0F),  Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(2.7917F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(3.1667F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(3.25F,   KeyframeAnimations.degreeVec(42.5F, -0.25F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.degreeVec(45.5F, -0.5F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(-20.0F, 0.0F, 0.0F),    Interpolations.CATMULLROM),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),      Interpolations.LINEAR)
        ))
        .addAnimation("head", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.posVec(0.0F, 0.0F, -2.5F),   Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.posVec(0.0F, 0.0F, -2.0F),   Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.posVec(0.0F, 0.0F, -2.0F),   Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.posVec(0.0F, 0.0F, -2.0F),   Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.posVec(0.0F, 0.0F, -2.0F),   Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.posVec(0.0F, 0.0F, -2.0F),   Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.posVec(0.0F, -1.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),    Interpolations.LINEAR)
        ))
        .addAnimation("left_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(35.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.2917F, KeyframeAnimations.degreeVec(19.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(-15.0F, 0.0F, 7.5F),   Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(-7.5F, 0.0F, -5.0F),   Interpolations.LINEAR),
            new Keyframe(1.0833F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.degreeVec(-3.0F, 1.5F, -17.0F),  Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(1.9167F, KeyframeAnimations.degreeVec(-48.75F, 0.0F, 5.0F),  Interpolations.LINEAR),
            new Keyframe(2.0F,    KeyframeAnimations.degreeVec(-65.0F, 2.5F, 0.5F),   Interpolations.LINEAR),
            new Keyframe(2.0833F, KeyframeAnimations.degreeVec(-45.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(2.1667F, KeyframeAnimations.degreeVec(-40.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.degreeVec(-40.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(2.625F,  KeyframeAnimations.degreeVec(11.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.degreeVec(23.25F, 0.0F, 3.75F),  Interpolations.LINEAR),
            new Keyframe(2.75F,   KeyframeAnimations.degreeVec(25.5F, 2.0F, 6.0F),    Interpolations.LINEAR),
            new Keyframe(2.8333F, KeyframeAnimations.degreeVec(10.0F, -0.5F, 0.75F),  Interpolations.LINEAR),
            new Keyframe(3.625F,  KeyframeAnimations.degreeVec(10.0F, -0.5F, 0.75F),  Interpolations.LINEAR),
            new Keyframe(3.7083F, KeyframeAnimations.degreeVec(-25.0F, 0.25F, -1.0F), Interpolations.LINEAR),
            new Keyframe(3.7917F, KeyframeAnimations.degreeVec(-19.0F, 0.0F, -1.0F),  Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(2.5F, 0.2F, -0.5F),    Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR)
        ))
        .addAnimation("left_ear", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.posVec(-0.125F, -0.6553F, 0.1589F), Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.posVec(-0.0502F, -0.1915F, -0.0518F),Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.posVec(-0.2423F, -0.1025F, 0.0261F), Interpolations.LINEAR),
            new Keyframe(1.0833F, KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.posVec(-0.3F, -0.3F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(1.7917F, KeyframeAnimations.posVec(-0.095F, -0.15F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(2.0F,    KeyframeAnimations.posVec(-0.025F, -0.575F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.posVec(-0.065F, -0.575F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(2.625F,  KeyframeAnimations.posVec(-0.025F, -0.25F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(2.75F,   KeyframeAnimations.posVec(-0.025F, -0.25F, 0.25F),     Interpolations.LINEAR),
            new Keyframe(2.7917F, KeyframeAnimations.posVec(-0.025F, -0.25F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(2.8333F, KeyframeAnimations.posVec(-0.025F, -0.25F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(3.625F,  KeyframeAnimations.posVec(-0.025F, -0.25F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(-0.025F, 0.0F, 0.0F),        Interpolations.LINEAR)
        ))
        .addAnimation("right_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.degreeVec(35.0F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(-22.3423F, -2.5587F, 5.4476F),Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(-11.17F, -1.28F, -21.03F), Interpolations.LINEAR),
            new Keyframe(1.0833F, KeyframeAnimations.degreeVec(-4.1101F, 3.0703F, -18.1443F),Interpolations.LINEAR),
            new Keyframe(1.125F,  KeyframeAnimations.degreeVec(-0.0844F, 3.027F, -9.5338F),Interpolations.LINEAR),
            new Keyframe(1.5417F, KeyframeAnimations.degreeVec(-0.0844F, 3.027F, -9.5338F),Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.degreeVec(-1.5F, 1.0F, -14.5F),      Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR),
            new Keyframe(1.9167F, KeyframeAnimations.degreeVec(-45.0F, 0.0F, 5.0F),       Interpolations.LINEAR),
            new Keyframe(2.0F,    KeyframeAnimations.degreeVec(-60.0F, 1.0F, 5.0F),       Interpolations.LINEAR),
            new Keyframe(2.0833F, KeyframeAnimations.degreeVec(-50.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.degreeVec(-50.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(2.625F,  KeyframeAnimations.degreeVec(16.0F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.degreeVec(25.5F, 0.0F, 0.0F),        Interpolations.LINEAR),
            new Keyframe(2.7917F, KeyframeAnimations.degreeVec(5.25F, 0.5F, -2.0F),       Interpolations.LINEAR),
            new Keyframe(2.8333F, KeyframeAnimations.degreeVec(8.5F, 1.0F, -4.0F),        Interpolations.LINEAR),
            new Keyframe(3.625F,  KeyframeAnimations.degreeVec(8.5F, 1.0F, -4.0F),        Interpolations.LINEAR),
            new Keyframe(3.7083F, KeyframeAnimations.degreeVec(-37.5F, 0.25F, -1.5F),     Interpolations.LINEAR),
            new Keyframe(3.7917F, KeyframeAnimations.degreeVec(-23.5F, 0.0F, -1.0F),      Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(10.0F, 0.25F, -0.5F),      Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),         Interpolations.LINEAR)
        ))
        .addAnimation("right_ear", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.posVec(0.075F, -0.4587F, 0.1769F),Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.75F,   KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.875F,  KeyframeAnimations.posVec(0.13F, -0.15F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.posVec(0.125F, -0.2F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.posVec(0.0182F, -0.4258F, 0.0581F),Interpolations.LINEAR),
            new Keyframe(1.0833F, KeyframeAnimations.posVec(0.02F, -0.36F, 0.02F),    Interpolations.LINEAR),
            new Keyframe(1.125F,  KeyframeAnimations.posVec(0.025F, -0.175F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(1.5417F, KeyframeAnimations.posVec(0.025F, -0.175F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(2.0F,    KeyframeAnimations.posVec(0.1F, -0.55F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(2.0833F, KeyframeAnimations.posVec(0.025F, -0.5F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(2.5417F, KeyframeAnimations.posVec(0.025F, -0.5F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(2.5833F, KeyframeAnimations.posVec(0.025F, -0.25F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(2.7083F, KeyframeAnimations.posVec(0.025F, -0.25F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(2.8333F, KeyframeAnimations.posVec(0.025F, -0.25F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.625F,  KeyframeAnimations.posVec(0.025F, -0.25F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.025F, 0.0F, 0.0F),      Interpolations.LINEAR)
        ))
        .addAnimation("right_front_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.degreeVec(60.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.4167F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(0.8333F, KeyframeAnimations.degreeVec(38.5F, 15.0F, -9.5F),    Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(39.5F, 7.0F, -4.5F),     Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.degreeVec(36.5F, 28.5F, -16.0F),   Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.degreeVec(38.5F, 20.0F, -10.5F),   Interpolations.LINEAR),
            new Keyframe(3.5F,    KeyframeAnimations.degreeVec(38.5F, 20.0F, -10.5F),   Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(3.75F,   KeyframeAnimations.degreeVec(12.5F, 0.0F, 0.0F),      Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),       Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),       Interpolations.LINEAR)
        ))
        .addAnimation("right_front_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.1667F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.4167F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.75F,   KeyframeAnimations.posVec(0.0F, 0.5F, 0.5F), Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.posVec(0.0F, 1.0F, -0.5F),Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("left_front_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,    KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.375F,  KeyframeAnimations.degreeVec(70.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.4583F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.8333F, KeyframeAnimations.degreeVec(40.0F, 9.0F, -1.0F),   Interpolations.LINEAR),
            new Keyframe(0.9167F, KeyframeAnimations.degreeVec(39.5F, 5.0F, -4.5F),   Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(1.75F,   KeyframeAnimations.degreeVec(37.5F, -24.5F, 13.0F), Interpolations.LINEAR),
            new Keyframe(1.8333F, KeyframeAnimations.degreeVec(39.5F, -15.5F, 8.0F),  Interpolations.LINEAR),
            new Keyframe(3.5F,    KeyframeAnimations.degreeVec(39.5F, -15.5F, 8.0F),  Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.degreeVec(40.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.75F,   KeyframeAnimations.degreeVec(10.5F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR)
        ))
        .addAnimation("left_front_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.2083F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.375F,  KeyframeAnimations.posVec(0.0F, 0.8F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.4583F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(0.7083F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.0F,    KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(1.6667F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.5833F, KeyframeAnimations.posVec(0.0F, 0.6F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.75F,   KeyframeAnimations.posVec(0.0F, 0.5F, 0.0F), Interpolations.LINEAR),
            new Keyframe(3.8333F, KeyframeAnimations.posVec(0.0F, 1.0F, -0.5F),Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("frontlegs", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,    KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),              Interpolations.LINEAR),
            new Keyframe(0.2917F, KeyframeAnimations.posVec(0.0F, 0.1981F, 0.0278F),        Interpolations.CATMULLROM),
            new Keyframe(1.5F,    KeyframeAnimations.posVec(0.0F, 0.2F, 0.03F),             Interpolations.CATMULLROM),
            new Keyframe(1.8333F, KeyframeAnimations.posVec(-0.0261F, 0.005F, -0.0061F),    Interpolations.LINEAR),
            new Keyframe(3.625F,  KeyframeAnimations.posVec(-0.03F, 0.01F, -0.01F),         Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),              Interpolations.LINEAR)
        ))
        .addAnimation("right_hind_leg", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F, KeyframeAnimations.degreeVec(0.0F, -2.5F, 0.0F), Interpolations.LINEAR)
        ))
        .addAnimation("right_hind_leg", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F, KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F), Interpolations.LINEAR)
        ))
        // Cloud: gentle float during idle — breathes up and down over the 4 s cycle
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.5F,  KeyframeAnimations.posVec(0.0F, -0.35F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.0F,  KeyframeAnimations.posVec(0.0F, -0.55F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(1.5F,  KeyframeAnimations.posVec(0.0F, -0.35F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(2.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(2.5F,  KeyframeAnimations.posVec(0.0F, 0.25F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(3.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(3.5F,  KeyframeAnimations.posVec(0.0F, -0.2F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(4.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.LINEAR)
        ))
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F, KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F),         Interpolations.LINEAR),
            new Keyframe(1.0F, KeyframeAnimations.scaleVec(1.04F, 1.04F, 1.04F),      Interpolations.CATMULLROM),
            new Keyframe(2.0F, KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F),         Interpolations.CATMULLROM),
            new Keyframe(3.0F, KeyframeAnimations.scaleVec(1.02F, 1.02F, 1.02F),      Interpolations.CATMULLROM),
            new Keyframe(4.0F, KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F),         Interpolations.LINEAR)
        ))
        // Torso compresses while sitting: XZ widen, Y flattens — cuts floor clip, looks settled
        .addAnimation("torso", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F,    KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR),
            new Keyframe(0.25F,   KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.LINEAR),
            new Keyframe(0.3333F, KeyframeAnimations.scaleVec(1.05F, 0.85F, 1.05F), Interpolations.CATMULLROM),
            new Keyframe(3.8333F, KeyframeAnimations.scaleVec(1.05F, 0.85F, 1.05F), Interpolations.LINEAR),
            new Keyframe(3.9167F, KeyframeAnimations.scaleVec(1.0F,  1.0F,  1.0F),  Interpolations.CATMULLROM)
        ))
        .build();

    // -------------------------------------------------------------------------
    // AIR_PUFF  (0.6 s, one-shot) — fires when puffiness > 0 (aerial jump ability)
    //   Cloud balloons out, body rises, legs tuck, head tilts up, tail wags.
    // -------------------------------------------------------------------------
    public static final AnimationDefinition AIR_PUFF = AnimationDefinition.Builder.withLength(0.6F)
        // Cloud balloons dramatically — the signature Aether puff
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.SCALE,
            new Keyframe(0.0F,  KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F),          Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.scaleVec(1.45F, 1.45F, 1.45F),        Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.scaleVec(1.38F, 1.38F, 1.38F),        Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.scaleVec(1.0F, 1.0F, 1.0F),           Interpolations.CATMULLROM)
        ))
        .addAnimation("cloud", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.posVec(0.0F, -1.5F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.posVec(0.0F, -1.2F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM)
        ))
        // Body lifts slightly off the ground during the puff
        .addAnimation("body", new AnimationChannel(AnimationChannel.Targets.POSITION,
            new Keyframe(0.0F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.posVec(0.0F, -0.8F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.posVec(0.0F, -0.6F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.posVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM)
        ))
        // Legs tuck inward for the floating silhouette
        .addAnimation("frontlegs", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),   Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.degreeVec(-40.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.degreeVec(-35.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM)
        ))
        .addAnimation("backlegs", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),  Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.degreeVec(65.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.degreeVec(58.0F, 0.0F, 0.0F), Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),  Interpolations.CATMULLROM)
        ))
        // Head tilts up excitedly
        .addAnimation("head", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.15F, KeyframeAnimations.degreeVec(-18.0F, 0.0F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.degreeVec(-12.0F, 0.0F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.CATMULLROM)
        ))
        // Ears perk up and spring outward
        .addAnimation("left_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.1F,  KeyframeAnimations.degreeVec(-12.0F, 0.0F, 9.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.25F, KeyframeAnimations.degreeVec(10.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.CATMULLROM)
        ))
        .addAnimation("right_ear", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.LINEAR),
            new Keyframe(0.1F,  KeyframeAnimations.degreeVec(-12.0F, 0.0F, -9.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.25F, KeyframeAnimations.degreeVec(10.0F, 0.0F, 0.0F),    Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),     Interpolations.CATMULLROM)
        ))
        // Tail wags rapidly with excitement
        .addAnimation("tail", new AnimationChannel(AnimationChannel.Targets.ROTATION,
            new Keyframe(0.0F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.LINEAR),
            new Keyframe(0.1F,  KeyframeAnimations.degreeVec(22.0F, 6.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(0.2F,  KeyframeAnimations.degreeVec(32.0F, -6.0F, 0.0F),  Interpolations.CATMULLROM),
            new Keyframe(0.35F, KeyframeAnimations.degreeVec(26.0F, 0.0F, 0.0F),   Interpolations.CATMULLROM),
            new Keyframe(0.6F,  KeyframeAnimations.degreeVec(0.0F, 0.0F, 0.0F),    Interpolations.CATMULLROM)
        ))
        .build();
}
