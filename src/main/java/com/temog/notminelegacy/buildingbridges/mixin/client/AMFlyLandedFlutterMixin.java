package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.client.model.ModelFly;
import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMFlyLandable;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-side resting pose for a corpse-landed fly (see
 * {@link com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMFlyCorpseAttractionGoal}).
 *
 * <p>AM's own {@code setupAnim} already has a folded-wings/still-legs branch gated on
 * {@code onGround() && velocity ≈ 0}, but real vanilla {@code onGround()} proved unreliable as a
 * landed signal in practice (see that goal's class javadoc for the redesign story) — this instead
 * reads the explicit synced {@link IAMFlyLandable} flag the goal now owns directly, overriding the
 * wing pose outright whenever it's true: folded, with a brief periodic pulse on top — the "quick
 * flutter, like real flies do when landed" look the corpse-fly request asked for, instead of either
 * the full flight flap or a permanently rigid fold.
 */
@Mixin(value = ModelFly.class, remap = false)
public abstract class AMFlyLandedFlutterMixin {

    /** Base fold angle either side of the body, matching AM's own onGround() pose. */
    private static final float BASE_FOLD = (float) Math.toRadians(35.0D);
    /** How much wider the fold briefly opens during a flutter pulse. */
    private static final float FLUTTER_AMPLITUDE = (float) Math.toRadians(20.0D);
    /** Full pulse cycle length (ticks) — a short twitch, then a long still gap. */
    private static final float FLUTTER_PERIOD_TICKS = 70.0F;
    /** How much of the period is spent actually pulsing; the rest is held still. */
    private static final float FLUTTER_BURST_TICKS = 8.0F;

    @Shadow @Final private AdvancedModelBox left_wing;
    @Shadow @Final private AdvancedModelBox right_wing;

    @Inject(
        method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityFly;FFFFF)V",
        at = @At("TAIL"),
        remap = false)
    private void buildingbridges$landedFlutter(EntityFly entityIn, float limbSwing, float limbSwingAmount,
                                                float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(entityIn instanceof IAMFlyLandable landable) || !landable.buildingbridges$isLandedOnCorpse()) {
            return;
        }
        float phase = ageInTicks % FLUTTER_PERIOD_TICKS;
        float pulse = 0.0F;
        if (phase < FLUTTER_BURST_TICKS) {
            pulse = Mth.sin((phase / FLUTTER_BURST_TICKS) * (float) Math.PI) * FLUTTER_AMPLITUDE;
        }
        left_wing.rotateAngleZ = -(BASE_FOLD + pulse);
        right_wing.rotateAngleZ = BASE_FOLD + pulse;
    }
}
