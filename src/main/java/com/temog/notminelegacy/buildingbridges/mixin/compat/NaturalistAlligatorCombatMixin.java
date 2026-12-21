package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.starfish_studios.naturalist.common.entity.Alligator;
import com.temog.notminelegacy.buildingbridges.compat.CrocodilianFleeGoal;
import com.temog.notminelegacy.buildingbridges.compat.GripEjectionSupport;
import com.temog.notminelegacy.buildingbridges.compat.GripHoldGoal;
import com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IAlligatorCombat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Ports the per-tick half of AM Crocodile's combat system onto Naturalist's Alligator: death-roll
 * damage while dragging a grabbed victim (see {@code AlligatorGrabAttackMixin} for the grab
 * itself), a synced stun-tick counter with the same struggle-particle visual, a dynamic aggro
 * speed boost, a MixedBlessings "immobilized" top-up for as long as a victim stays gripped, a
 * target-changed grip ejection (releases immediately, no flee, the instant Alligator's own target
 * no longer matches the entity it's gripping — see
 * {@code GripEjectionSupport#shouldEjectForTargetChange}), and a health-triggered grip ejection
 * (see {@code GripEjectionSupport}/{@code CrocodilianFleeGoal}) — none of the last four exist on AM
 * Crocodile itself; they were added per explicit user request alongside the grab/death-roll port.
 * Direct numbers/logic for the death-roll/stun/speed pieces ported from
 * {@code EntityCrocodile.tick()}.
 *
 * <p>Land speed matches Crocodile's own literal values now (0.25 resting / 0.28 with a target) —
 * user feedback confirmed the previous proportional scaling (0.2 -> 0.224, keeping Alligator's
 * lower native base) still felt far too slow next to Crocodile on land, so this now overrides
 * Alligator's native 0.2 base outright rather than merely scaling it.
 */
/**
 * Dispatch mixin onto vanilla {@code Mob} rather than the string-targeted {@code Alligator} —
 * {@code defineSynchedData}/{@code registerGoals}/{@code aiStep} are genuine vanilla overrides
 * and Mixin's refmap AP does not cover a vanilla-inherited method reached through a third-party
 * class reference (see {@code NaturalistAlligatorNestTargetVetoMixin}'s javadoc). Confirmed via
 * bytecode that Alligator's own {@code aiStep()} unconditionally calls {@code super.aiStep()}
 * (resolving through the empty {@code NaturalistAnimal} to {@code Animal.aiStep()}, which itself
 * unconditionally calls further up to {@code Mob.aiStep()}), so a TAIL inject on {@code Mob}
 * still fires every Alligator tick.
 *
 * <p>Not {@code extends Mob}: Mixin rejects a mixin whose Java supertype IS its own exact
 * {@code @Mixin} target ("Super class of mixin was not found in the hierarchy of target class",
 * confirmed empirically) — the declared supertype must be a proper ancestor, never the same
 * class.
 *
 * <p><b>Correction (caught by an actual smoke-tested boot with a forced {@code --rerun-tasks}
 * rebuild, not by compileJava):</b> {@code entityData} is declared on {@code Entity}, not
 * {@code Mob} — {@code @Shadow}ing it against a {@code Mob} target throws a FATAL
 * {@code InvalidMixinException} at boot, and it's {@code protected} so a plain cast can't reach
 * it either. Fixed by {@code extends LivingEntity} (a genuine ancestor of {@code Mob}) instead of
 * no supertype — {@code entityData} becomes reachable via ordinary protected inheritance.
 * {@code goalSelector} stays {@code @Shadow} — confirmed genuinely declared on {@code Mob} via
 * {@code build/createMcpToSrg/output.tsrg}.
 */
@Mixin(Mob.class)
public abstract class NaturalistAlligatorCombatMixin extends LivingEntity implements IAlligatorCombat {

    protected NaturalistAlligatorCombatMixin(EntityType<? extends LivingEntity> entityType, Level level) {
        super(entityType, level);
    }

    @Unique private static EntityDataAccessor<Integer> BB_STUN_TICKS;

    @Unique private int bb$deathRollTick = 0;
    @Unique private CrocodilianFleeGoal bb$fleeGoal;
    // -1 means "no active grip session." See GripEjectionSupport for the full session semantics.
    @Unique private float bb$gripStartHealth = -1F;
    // True once the master switch was seen off, so the cleanup runs exactly once per switch-off.
    @Unique private boolean bb$bridgeWasOff = false;

    @Shadow public GoalSelector goalSelector;

    // NOT a static initializer: this mixin targets Mob, so a static block here is merged into Mob.<clinit>, which
    // runs BEFORE Animal/Alligator are initialised. defineId(Alligator.class) at that moment hands out ids right
    // after Mob's own, colliding later with AgeableMob/Alligator fields ("Duplicate id value for N!"; see the same
    // fix in NaturalistBearTamingMixin). The accessor is allocated lazily on the first Alligator construction.
    @Unique private static volatile boolean bb$stunAccessorReady;

    @Unique
    private static synchronized void bb$ensureStunAccessor() {
        if (bb$stunAccessorReady) return;
        BB_STUN_TICKS = SynchedEntityData.defineId(Alligator.class, EntityDataSerializers.INT);
        bb$stunAccessorReady = true;
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void bb$initStunData(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator)) return;
        bb$ensureStunAccessor();
        this.entityData.define(BB_STUN_TICKS, 0);
    }

    // Tied with AlligatorSitGoal at priority 0 (highest precedence) so a triggered flee preempts
    // the attack goal (priority 2) immediately — the two states rarely coincide in practice (a
    // sitting/passive tamed alligator wouldn't normally also be mid-grab needing to eject). Also
    // registers GripHoldGoal at the same priority — see that class for why disabling only the
    // melee/chase goal wasn't enough (it just freed the MOVE flag for Alligator's other, equally
    // ungated movement goals). The two goals are temporally exclusive: GripHoldGoal.canUse() goes
    // false the instant a passenger is released (same tick bb$fleeGoal.activate() is called), so
    // they never actually compete for the flags they share.
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void bb$addFleeGoal(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;
        bb$fleeGoal = new CrocodilianFleeGoal(self);
        this.goalSelector.addGoal(0, SwitchedGoal.on(NaturalistAlligatorToggle::on, bb$fleeGoal));
        this.goalSelector.addGoal(0, SwitchedGoal.on(NaturalistAlligatorToggle::on, new GripHoldGoal(self)));
    }

    @Inject(method = "aiStep", at = @At("TAIL"))
    private void bb$combatTick(CallbackInfo ci) {
        if (!(((Object) this) instanceof Alligator self)) return;

        // Master switch off (server side): release any grip and clear stun/flee once, then leave Naturalist's
        // own combat alone. Taming data is kept so switching back on resumes cleanly.
        if (!self.level().isClientSide() && !NaturalistAlligatorToggle.on()) {
            if (!bb$bridgeWasOff) {
                bb$bridgeWasOff = true;
                for (Entity passenger : List.copyOf(self.getPassengers())) {
                    passenger.stopRiding();
                }
                if (this.entityData.get(BB_STUN_TICKS) != 0) {
                    this.entityData.set(BB_STUN_TICKS, 0);
                }
                bb$deathRollTick = 0;
                bb$gripStartHealth = -1F;
                if (bb$fleeGoal != null) {
                    bb$fleeGoal.cancel();
                }
            }
            return;
        }
        bb$bridgeWasOff = false;

        if (!self.level().isClientSide()) {
            if (self.getPassengers().isEmpty()) {
                // No active grip — clear the session baseline so the next grab starts fresh.
                bb$gripStartHealth = -1F;
            } else {
                Entity victim = self.getPassengers().get(0);

                // Target-changed ejection: the instant Alligator's own target no longer matches
                // the victim it's gripping, release immediately with no flee — see
                // GripEjectionSupport#shouldEjectForTargetChange for why this skips the flee the
                // health ejection below uses. Checked first so a target change always wins over
                // the health check on the same tick.
                if (GripEjectionSupport.shouldEjectForTargetChange(self.getTarget(), victim)) {
                    for (Entity passenger : List.copyOf(self.getPassengers())) {
                        passenger.stopRiding();
                    }
                } else {
                    if (bb$gripStartHealth < 0F) {
                        // First tick of this grip session: snapshot health as its baseline.
                        bb$gripStartHealth = self.getHealth();
                    }

                    // Grip ejection: THIS session's damage brought health down to <=20% forces the
                    // grip open and starts a brief flee, rather than continuing to hold/death-roll a
                    // victim while nearly dead. Checked before the immobilize top-up below so an
                    // ejected passenger isn't re-topped-up the same tick it's released.
                    if (GripEjectionSupport.shouldEjectForHealth(bb$gripStartHealth, self.getHealth(), self.getMaxHealth())) {
                        for (Entity passenger : List.copyOf(self.getPassengers())) {
                            passenger.stopRiding();
                        }
                        bb$fleeGoal.activate(self.getTarget(), GripEjectionSupport.FLEE_DURATION_TICKS);
                    }
                }
            }

            // Immobilize-top-up: as long as ANY passenger is still gripped (independent of the
            // death-roll's water/target gating below — a victim grabbed on dry land is still
            // "in the grip" even before/without ever death-rolling), keep MixedBlessings'
            // "immobilized" effect topped up on them. See MixedBlessingsEffectBridge for the exact
            // semantics (not a timed one-shot — tops up to a ceiling every tick while gripped, then
            // is left alone to count down and clear naturally the instant they're no longer a
            // passenger).
            for (Entity passenger : self.getPassengers()) {
                if (passenger instanceof LivingEntity riderEntity) {
                    MixedBlessingsEffectBridge.topUpGripImmobilize(riderEntity);
                }
            }

            // Death roll: 5 damage every 10 ticks within 5 blocks while a grabbed victim rides us
            // in water. Matches EntityCrocodile.tick()'s ANIMATION_DEATHROLL branch exactly, minus
            // the Citadel Animation state itself (Alligator has none) — the tick counter here plays
            // the same role as Crocodile's getAnimationTick() % 10 == 0 check.
            LivingEntity target = self.getTarget();
            boolean rolling = target != null && target.getVehicle() == self && self.isInWater()
                    && (self.level().getDifficulty() != Difficulty.PEACEFUL || !(target instanceof Player));
            if (rolling) {
                bb$deathRollTick++;
                if (bb$deathRollTick % 10 == 0 && self.distanceTo(target) < 5D) {
                    target.hurt(self.damageSources().mobAttack(self), 5F);
                }
                self.getNavigation().stop();
            } else {
                bb$deathRollTick = 0;
            }

            // Dynamic aggro speed — Crocodile rewrites the attribute base value directly (not a
            // modifier) while it has a target, reverting once the target clears. Compared by
            // value rather than edge-triggered off a "did hasTarget change" flag — the old
            // edge-triggered version never applied the resting override at all on a mob that never
            // acquired a target since spawn (both starting states are "false", so no edge fires),
            // silently leaving Alligator's slow native 0.2 base in place.
            double desiredSpeed = self.getTarget() != null ? 0.28D : 0.25D;
            AttributeInstance speed = self.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null && speed.getBaseValue() != desiredSpeed) {
                speed.setBaseValue(desiredSpeed);
            }
        }

        // Stun countdown + struggle-particle ring — runs both sides like Crocodile's own, so the
        // client can render particles without waiting on a sync packet each tick.
        int stunTicks = this.entityData.get(BB_STUN_TICKS);
        if (stunTicks > 0) {
            this.entityData.set(BB_STUN_TICKS, stunTicks - 1);
            if (self.level().isClientSide()) {
                float angle = self.yBodyRot * Mth.DEG_TO_RAD;
                double headX = 1.5D * self.getScale() * Mth.sin(Mth.PI + angle);
                double headZ = 1.5D * self.getScale() * Mth.cos(angle);
                for (int i = 0; i < 5; i++) {
                    float innerAngle = Mth.DEG_TO_RAD * (self.yBodyRot + self.tickCount * 5) * (i + 1);
                    double extraX = 0.5D * Mth.sin((float) (Math.PI + innerAngle));
                    double extraZ = 0.5D * Mth.cos(innerAngle);
                    self.level().addParticle(ParticleTypes.CRIT, true,
                            self.getX() + headX + extraX, self.getEyeY() + 0.5D, self.getZ() + headZ + extraZ,
                            0, 0, 0);
                }
            }
        }
    }

    @Override
    public int buildingbridges$getStunTicks() {
        return this.entityData.get(BB_STUN_TICKS);
    }

    @Override
    public void buildingbridges$setStunTicks(int ticks) {
        this.entityData.set(BB_STUN_TICKS, ticks);
    }

    // bb$fleeGoal is assigned from registerGoals()'s TAIL inject, which vanilla's own Mob
    // constructor only calls when `!level.isClientSide` (see Mob's ctor) — so on the client-side
    // copy of every Alligator, this field is permanently null. AlligatorLivingEntityMixin's
    // hurt() hook calls these two methods unconditionally on both sides (client-side attack
    // prediction calls hurt() too), so both must tolerate a null goal instead of crashing.
    @Override
    public void buildingbridges$cancelFlee() {
        if (bb$fleeGoal != null) {
            bb$fleeGoal.cancel();
        }
    }

    @Override
    public LivingEntity buildingbridges$getFleeTarget() {
        return bb$fleeGoal != null ? bb$fleeGoal.getFleeFrom() : null;
    }

    @Override
    public void buildingbridges$activateFlee(LivingEntity fleeFrom, int durationTicks) {
        if (bb$fleeGoal != null) {
            bb$fleeGoal.activate(fleeFrom, durationTicks);
        }
    }
}
