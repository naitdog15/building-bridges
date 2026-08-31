package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.github.alexthe666.alexsmobs.client.model.ModelRhinoceros;
import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Foot-stamp wind-up pose for the AM Rhinoceros — the "about to charge" tell, ported from
 * Naturalist's GeckoLib {@code animation.sf_nba.rhino.foot} clip.
 *
 * <p>Naturalist plays that clip (client-side) whenever {@code hasChargeCooldown() && hasTarget()}
 * — i.e. for the whole charge wind-up — and it does three things: lowers the <b>head</b> ~22.5°,
 * lifts-and-stamps the <b>front-right leg</b> (its {@code right_arm} bone; the foot rides up then
 * slams back to the ground), and fires a "scrape" <b>sound</b> keyframe on each stamp (twice per
 * its 2-second loop = once per second).
 *
 * <p>AM's rhino is a <b>Citadel</b> {@code AdvancedEntityModel}, not GeckoLib, so there is no clip
 * to play — the pose is reproduced by hand on the {@code AdvancedModelBox} bones at the
 * {@code setupAnim} TAIL (after AM's own walk/idle posing + {@code resetToDefaultPose()}, so it
 * wins). Same pose-by-hand pattern as {@code ModelRhinocerosSleepMixin} (and the bear cub).
 * The scrape sound is played server-side by {@code AMRhinocerosPrepareChargeGoal} on the SAME
 * {@link IRhinocerosBridge#PREPARE_STOMP_CYCLE} beat (both age-locked to the entity tick), so
 * sound and stamp coincide.
 *
 * <p>Driven by the synced {@link IRhinocerosBridge#buildingbridges$isPreparing()} flag, so it
 * only shows during the wind-up (never during the run or when idle). All the shape constants are
 * cosmetic and tunable at a client — {@link #BB$HEAD_DOWN} is the one most likely to want tuning
 * (AM's head already rests pitched down, so this stacks on top of that).
 */
@Mixin(value = ModelRhinoceros.class, remap = false)
public abstract class ModelRhinocerosPrepareChargeMixin {

    /** Stamp period in ticks — one stamp/second, matching Naturalist's clip. */
    @Unique private static final float BB$CYCLE    = IRhinocerosBridge.PREPARE_STOMP_CYCLE;
    /** How far the front-right foot rides up before each stamp (model px). Pronounced so the tell reads clearly. */
    @Unique private static final float BB$LIFT_PX  = 5.0F;
    /** Forward paw-swing of that leg at the top of the lift (a bull-like paw before the stamp). */
    @Unique private static final float BB$PAW_ROT  = (float) Math.toRadians(35.0);
    /** Extra head-down tilt for the charging posture (Naturalist uses 22.5°). Primary tunable. */
    @Unique private static final float BB$HEAD_DOWN = (float) Math.toRadians(22.5);
    /** Forward lean of the whole front of the rhino — braces the body low, "about to charge". */
    @Unique private static final float BB$BODY_LEAN = (float) Math.toRadians(8.0);

    @Shadow @Final private AdvancedModelBox body;       // whole trunk (child of root)
    @Shadow @Final private AdvancedModelBox head;
    @Shadow @Final private AdvancedModelBox rightArm;   // front-right leg (Naturalist's "right_arm")

    @Inject(
        method = "setupAnim(Lcom/github/alexthe666/alexsmobs/entity/EntityRhinoceros;FFFFF)V",
        at = @At("TAIL"),
        remap = false)
    private void bb$footStampPose(EntityRhinoceros rhino, float limbSwing, float limbSwingAmount,
                                  float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(rhino instanceof IRhinocerosBridge bridge) || !bridge.buildingbridges$isPreparing()) return;

        // Phase within the current stamp cycle. Age-locked (ageInTicks ≈ entity tickCount) so the
        // client visual lands on the same beat as the server scrape sound (tickCount % CYCLE == 0).
        // phase 0 = foot planted/impact; the leg lifts and returns over the back half of the cycle.
        float phase = (ageInTicks % BB$CYCLE) / BB$CYCLE;
        // Planted for the first half; a smooth up-and-back-down over the second half that slams
        // home right at phase 0 of the next cycle (sin peaks at phase 0.75, is 0 at 0.5 and 1.0).
        float lift = phase < 0.5F ? 0.0F : Mth.sin((phase - 0.5F) * 2.0F * Mth.PI);

        // Lift + paw the front-right leg (Naturalist's right_arm stamp). resetToDefaultPose() runs
        // each frame inside animate(), so these are set fresh (no accumulation); -Y is up in model
        // space, so subtracting from the default rotation-point Y raises the foot off the ground.
        rightArm.setRotationPoint(
                rightArm.defaultPositionX,
                rightArm.defaultPositionY - lift * BB$LIFT_PX,
                rightArm.defaultPositionZ);
        rightArm.rotateAngleX = -lift * BB$PAW_ROT;

        // Brace the trunk low and forward, and lower the head into the charging posture (both added
        // on top of AM's own posing) — together they make the wind-up unmistakable at a glance.
        body.rotateAngleX += BB$BODY_LEAN;
        head.rotateAngleX += BB$HEAD_DOWN;
    }
}
