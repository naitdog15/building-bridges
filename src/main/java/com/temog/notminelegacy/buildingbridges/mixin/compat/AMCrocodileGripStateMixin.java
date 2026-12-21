package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.github.alexthe666.alexsmobs.entity.EntityCrocodile;
import com.temog.notminelegacy.buildingbridges.compat.CrocodilianFleeGoal;
import com.temog.notminelegacy.buildingbridges.compat.GripEjectionSupport;
import com.temog.notminelegacy.buildingbridges.compat.GripSeatSafety;
import com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Five per-tick/per-hit grafts onto AM Crocodile's own native grab, none of which exist on
 * Crocodile itself — all added per explicit user request alongside the Alligator grab port:
 *
 * <ul>
 *   <li>Keeps MixedBlessings' "immobilized" effect topped up on whatever Crocodile's grab is
 *       currently carrying, for as long as the grip lasts (see {@link MixedBlessingsEffectBridge}
 *       for the exact not-timed, not-stackable semantics).</li>
 *   <li>Target-changed grip ejection: the instant the crocodile's own target no longer matches
 *       the victim it's gripping — another mob's attack retargeted it, the victim became
 *       untargetable (gamemode switch, etc.), or the target was simply cleared — the grip
 *       releases immediately, no flee (see {@link GripEjectionSupport#shouldEjectForTargetChange}).
 *       Checked before the health ejection below, since a target change means the AI already
 *       decided what happens next.</li>
 *   <li>Health-triggered grip ejection: dropping to &lt;=20% health while still gripping someone
 *       forces the grip open and starts a brief flee (see {@link GripEjectionSupport} /
 *       {@link CrocodilianFleeGoal}) instead of continuing to hold/death-roll a victim while
 *       nearly dead.</li>
 *   <li>Cancels an in-progress flee the instant the fled-from target lands a hit — "forgets the
 *       flight and reroutes to attack" instead of running out the flee timer while being actively
 *       fought back against.</li>
 *   <li>Fear-of-hippo proactive flee (2026-07-12): crocodile.json's {@code fears} (naturalist:hippo)
 *       had no live consumer at all — {@link
 *       com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMCrocodileNestDefenseGoal}, the
 *       only other BB goal touching this spec, reads only {@code neutral}/{@code nest_raiders}.
 *       Rather than bolt a second, unrelated reaction mechanism onto the crocodile, this arms the
 *       SAME {@link CrocodilianFleeGoal} the grip-ejection path above already owns and ticks —
 *       see {@link #bb$gripStateTick} for the throttled nearby-fear scan.</li>
 * </ul>
 *
 * <p>Crocodile's grab is entirely native AM code with no injectable method boundary around the
 * moment of the grab itself, but it always manifests as a normal vanilla passenger relationship
 * ({@code getPassengers()}), so the tick-based checks just run every tick — mirrors
 * {@code NaturalistAlligatorCombatMixin}'s identical per-tick logic for Alligator's own grab, kept
 * as a separate mixin (rather than a single shared generic-dispatch mixin checking both species)
 * so each stays gated to its own single mod, matching this project's established per-species
 * mixin-gating convention. Unlike Alligator, {@code hurt()} is declared directly on
 * {@code EntityCrocodile} itself, so the interrupt check can be a normal soft-target injection
 * here rather than needing a separate generic-dispatch mixin onto {@code LivingEntity}.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCrocodile")
public abstract class AMCrocodileGripStateMixin extends TamableAnimal {

    /** Nearby-fear scan radius/cadence for the fear-of-hippo flee — see {@link #bb$gripStateTick}. */
    private static final double FEAR_SCAN_RANGE = 10.0D;
    private static final int FEAR_SCAN_INTERVAL_TICKS = 10;
    private static final int FEAR_FLEE_DURATION_TICKS = 60;

    @Unique private CrocodilianFleeGoal bb$fleeGoal;
    // -1 means "no active grip session." See GripEjectionSupport for the full session semantics.
    @Unique private float bb$gripStartHealth = -1F;
    // Resolved once — the entity's own type never changes across a datapack reload.
    @Unique @Nullable private ResourceLocation bb$typeId;

    protected AMCrocodileGripStateMixin(EntityType<? extends TamableAnimal> entityType, Level level) {
        super(entityType, level);
        this.bb$typeId = ForgeRegistries.ENTITY_TYPES.getKey(entityType);
    }

    // Priority 3 is the one free goalSelector slot in AM's own listing (0 Sit, 1 Mate/LayEgg,
    // 2 BreathAir/FindWater/LeaveWater, 4 CrocodileAIMelee, 5 CrocodileAIRandomSwimming,
    // 6 RandomLookAround, 7 LookAtPlayer) — high enough precedence to preempt the melee goal (4).
    // AM overrides use official names in ForgeGradle runs and SRG names in installed Forge.
    // The annotation processor does not map these string-targeted third-party overrides.
    // Match either namespace explicitly; keep remapping off so both aliases survive unchanged.
    @Inject(method = {"registerGoals()V", "m_8099_()V"}, remap = false, at = @At("TAIL"))
    private void bb$addFleeGoal(CallbackInfo ci) {
        bb$fleeGoal = new CrocodilianFleeGoal((EntityCrocodile) (Object) this);
        this.goalSelector.addGoal(3, SwitchedGoal.on(AmMegafaunaToggle::on, bb$fleeGoal));
    }

    @Inject(method = {"tick()V", "m_8119_()V"}, remap = false, at = @At("TAIL"))
    private void bb$gripStateTick(CallbackInfo ci) {
        EntityCrocodile self = (EntityCrocodile) (Object) this;
        if (self.level().isClientSide()) return;
        // Master switch off: leave the native grab alone (no top-up, ejection, or fear flee).
        if (!AmMegafaunaToggle.on()) return;

        if (self.getPassengers().isEmpty()) {
            // No active grip — clear the session baseline so the next grab starts fresh.
            bb$gripStartHealth = -1F;
        } else {
            Entity victim = self.getPassengers().get(0);

            if (GripEjectionSupport.shouldEjectForTargetChange(self.getTarget(), victim)) {
                // Targeting moved off the gripped victim — release immediately, no flee (see
                // GripEjectionSupport for why this ejection path skips it).
                for (Entity passenger : List.copyOf(self.getPassengers())) {
                    passenger.stopRiding();
                }
            } else {
                if (bb$gripStartHealth < 0F) {
                    // First tick of this grip session: snapshot health as its baseline.
                    bb$gripStartHealth = self.getHealth();
                }

                if (GripEjectionSupport.shouldEjectForHealth(bb$gripStartHealth, self.getHealth(), self.getMaxHealth())) {
                    for (Entity passenger : List.copyOf(self.getPassengers())) {
                        passenger.stopRiding();
                    }
                    bb$fleeGoal.activate(self.getTarget(), GripEjectionSupport.FLEE_DURATION_TICKS);
                }
            }
        }

        for (Entity passenger : self.getPassengers()) {
            if (passenger instanceof LivingEntity rider) {
                MixedBlessingsEffectBridge.topUpGripImmobilize(rider);
            }
        }

        // Fear-of-hippo proactive flee (crocodile.json's fears — see class javadoc). Reuses the
        // same bb$fleeGoal the grip-ejection paths above already own instead of adding a second
        // reaction mechanism. Throttled to every FEAR_SCAN_INTERVAL_TICKS and skipped entirely
        // while a flee is already running — a full-tree entity scan doesn't need per-tick
        // freshness for a proactive avoidance check, and re-arming mid-flee would just reset the
        // same retreat that's already in progress.
        if (bb$fleeGoal != null && !bb$fleeGoal.isActive() && self.tickCount % FEAR_SCAN_INTERVAL_TICKS == 0) {
            EcosystemSpec spec = bb$typeId != null ? EcosystemLoader.get(bb$typeId) : null;
            if (spec != null && EcosystemSpec.RESPONSE_FLEE.equals(spec.defenseResponse) && !spec.fears.isEmpty()) {
                List<LivingEntity> feared = self.level().getEntitiesOfClass(LivingEntity.class,
                        self.getBoundingBox().inflate(FEAR_SCAN_RANGE),
                        e -> e != self && e.isAlive() && spec.isFear(e.getType()));
                if (!feared.isEmpty()) {
                    bb$fleeGoal.activate(feared.get(0), FEAR_FLEE_DURATION_TICKS);
                }
            }
        }
    }

    @Inject(
        method = {
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
        },
        remap = false, at = @At("HEAD")
    )
    private void bb$cancelFleeOnHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (!AmMegafaunaToggle.on() || bb$fleeGoal == null || !bb$fleeGoal.isActive()) return;
        Entity attacker = source.getEntity();
        if (attacker != null && attacker == bb$fleeGoal.getFleeFrom()) {
            bb$fleeGoal.cancel();
        }
    }

    // Terrain safety gate — see AlligatorGrabRiderMixin's own copy of this fix for the full
    // rationale (same verbatim jaw-seat math, same shoreline/wall-adjacent habitat, same
    // suffocation-trap risk since sneak-to-dismount is locked for the whole grip). Native
    // positionRider recomputes yBodyRot from getYRot() unconditionally at its own HEAD, so this
    // replicates that same computation (STARTING_ANGLE in AM's own Maths util == Mth.DEG_TO_RAD)
    // purely to predict the seat it's about to place the victim at; the real field write and
    // damage tick are left to native code untouched whenever the seat is clear. Uses
    // GripSeatSafety's precise (vanilla isInWall()-equivalent) check, not a blanket "any collision
    // anywhere in the body" one — the earlier blanket version rejected the seat near ordinary
    // underwater terrain constantly, breaking the death roll's own dive into open water.
    @Inject(
        method = {"positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V", "m_19956_(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V"}, remap = false,
        at = @At("HEAD"),
        cancellable = true
    )
    private void bb$safeSeatOrEject(Entity passenger, Entity.MoveFunction moveFunc, CallbackInfo ci) {
        if (!AmMegafaunaToggle.on()) return;
        EntityCrocodile self = (EntityCrocodile) (Object) this;
        if (!self.hasPassenger(passenger)) return;

        float bodyRot = Mth.wrapDegrees(self.getYRot() - 180F);
        float angle = bodyRot * Mth.DEG_TO_RAD;
        double seatX = self.getX() + 2D * Mth.sin((float) (Math.PI + angle));
        double seatY = self.getY() + 0.1D;
        double seatZ = self.getZ() + 2D * Mth.cos(angle);

        if (GripSeatSafety.wouldSuffocateAt(passenger, seatX, seatY, seatZ)) {
            passenger.stopRiding();
            // Without this, the crocodile's target field is untouched by stopRiding() and its own
            // melee goal (gated only on getPassengers().isEmpty(), per its native canUse()) could
            // immediately re-chase and re-grab the same victim from the same spot.
            if (!self.level().isClientSide() && bb$fleeGoal != null && passenger instanceof LivingEntity fleeFrom) {
                bb$fleeGoal.activate(fleeFrom, GripEjectionSupport.FLEE_DURATION_TICKS);
            }
            ci.cancel();
        }
    }
}
