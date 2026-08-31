package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.starfish_studios.naturalist.common.entity.Vulture;
import com.temog.notminelegacy.buildingbridges.compat.VulturePhase;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.INaturalistVultureFeeder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;

/**
 * Selects Naturalist vulture corpse-state clips through the entity's existing GeckoLib
 * controller.
 *
 * <p>Naturalist declares a private generic {@code predicate(AnimationState)} directly on
 * {@code Vulture}; that predicate unconditionally assigns its hardcoded
 * {@code animation.sf_nba.vulture.fly} animation. This HEAD injection reads the client-synced
 * ordinal from {@link INaturalistVultureFeeder}, resolves it defensively through
 * {@link VulturePhase#byOrdinal(int)}, and cancels the native predicate only when a corpse phase
 * has a replacement clip. {@link VulturePhase#IDLE} deliberately falls through so untouched
 * vultures retain Naturalist's normal flight animation and return semantics.
 *
 * <p><b>One controller only.</b> The animation is assigned with
 * {@code event.getController().setAnimation(...)} on the controller already evaluating this
 * predicate. Registering a second controller would let two controllers write the same body,
 * head, tail, and wing bones in one render pass, producing conflicting poses. One-shot landing
 * and takeoff clips use {@code thenPlayAndHold}; their final frames remain stable until the synced
 * state machine advances to perched or native flight rather than snapping back early.
 *
 * <p>The carrier guard is intentional optional-compat hygiene. If the companion state-carrier
 * mixin is absent for any reason, this injection leaves the native predicate completely intact
 * instead of assuming that every runtime {@code Vulture} implements the bridge interface.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Vulture", remap = false)
public abstract class NaturalistVultureAnimationMixin {

    private static final RawAnimation buildingbridges$GLIDE =
            RawAnimation.begin().thenLoop("animation.sf_nba.vulture.glide");
    private static final RawAnimation buildingbridges$LAND =
            RawAnimation.begin().thenPlayAndHold("animation.buildingbridges.vulture.land");
    private static final RawAnimation buildingbridges$PERCHED =
            RawAnimation.begin().thenLoop("animation.buildingbridges.vulture.perched");
    private static final RawAnimation buildingbridges$FEED =
            RawAnimation.begin().thenLoop("animation.buildingbridges.vulture.feed");
    private static final RawAnimation buildingbridges$TAKEOFF =
            RawAnimation.begin().thenPlayAndHold("animation.buildingbridges.vulture.takeoff");
    private static final RawAnimation buildingbridges$EAT =
            RawAnimation.begin().thenLoop("animation.buildingbridges.vulture.eat");

    /**
     * Overrides Naturalist's private generic predicate for non-idle corpse phases. The explicit
     * erased descriptor matches the verified 5.0pre5 runtime declaration and prevents accidental
     * selection of another method with the same source name.
     */
    @Inject(
        method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private <E extends Vulture> void buildingbridges$selectCorpseAnimation(
            AnimationState<E> event,
            CallbackInfoReturnable<PlayState> cir) {
        if (!((Object) this instanceof INaturalistVultureFeeder feeder)) {
            return;
        }

        RawAnimation animation = switch (VulturePhase.byOrdinal(
                feeder.buildingbridges$getVulturePhase())) {
            case CIRCLING -> buildingbridges$GLIDE;
            case DESCENDING -> buildingbridges$LAND;
            case PERCHED -> buildingbridges$PERCHED;
            case FEEDING -> buildingbridges$FEED;
            case EATING -> buildingbridges$EAT;
            case TAKEOFF -> buildingbridges$TAKEOFF;
            case IDLE -> null;
        };

        if (animation == null) {
            return;
        }

        event.getController().setAnimation(animation);
        cir.setReturnValue(PlayState.CONTINUE);
        cir.cancel();
    }
}
