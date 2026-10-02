package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Active tongue-hunt for {@code air_prey} (AM's {@code alexsmobs:fly}) — see
 * {@code data/buildingbridges/ecosystem/frog.json}'s {@code doc} block for the full writeup.
 *
 * <p>Native vanilla {@code Frog} already senses {@code alexsmobs:fly} as edible: AM's own
 * {@code data/minecraft/tags/entity_types/frog_food.json} adds it to {@code #minecraft:frog_food},
 * exactly what {@code Frog#canEat} checks, and the 10-block {@code FrogAttackablesSensor} picks
 * it up fine. The gap is the catch: the native brain behaviour {@code ShootTongue} only starts
 * once {@code AmphibiousPathNavigation} can compute a ground path ending within 1.75 blocks of
 * the target — a fly hovering above ground is normally outside that, so real catches are rare
 * and a failed attempt benches the fly for 100 ticks on {@code UNREACHABLE_TONGUE_TARGETS}.
 *
 * <p>This goal is a supplemental {@code goalSelector} entry — vanilla {@code Frog} never
 * overrides {@code registerGoals()} (all AI is Brain-driven), so its {@code goalSelector} is
 * otherwise empty and safe to add to directly (Mob still ticks {@code goalSelector} for
 * brain-driven mobs every frame, see {@code Mob#serverAiStep}). It deliberately never touches
 * Brain memory (bails if {@code ATTACK_TARGET} is already set) so it can't fight
 * {@code ShootTongue}/{@code StartAttacking} on the rare occasion the native path succeeds.
 *
 * <p>Movement is plain ground navigation toward the target's position; the catch itself uses a
 * wide 3D "tongue strike" range rather than requiring the frog to physically reach the fly's
 * exact airborne position — a real frog's tongue snaps upward well past its jump height. Reuses
 * vanilla's own {@code FROG_TONGUE}/{@code FROG_EAT} sounds and {@code Pose.USING_TONGUE}, but
 * NOT vanilla's own {@code FROG_TONGUE} keyframe animation — that's a fixed, forward-and-down
 * flick calibrated for ground food, which for an airborne target used to render as the tongue
 * snapping out horizontally, well below the fly. {@link #syncTongueAim()} instead publishes the
 * real pitch/yaw/distance to the target (via {@link IFrogTongueAim}, added to {@code Frog} by
 * {@code FrogTongueAimDataMixin}) once at the moment the strike fires, and
 * {@code FrogTongueAimModelMixin} overrides the client model's head/tongue transforms to actually
 * aim and stretch toward it. The whole strike (see {@link #STRIKE_EXTEND_TICKS}/{@link
 * #STRIKE_RETRACT_TICKS}) is also faster than vanilla's own 10-tick {@code ShootTongue} timing,
 * and the catch fires at the tongue's visual peak extension — not after a trailing "eat" phase —
 * so the kill reads as landing in lockstep with the tongue reaching the fly.
 *
 * <p>Hunts every species in {@code air_prey}, including {@code naturalist:firefly} — the frog
 * has no learned aversion to a firefly's chemical defenses, so it catches/eats one exactly like
 * any other prey, but {@link #applyToxicityIfNeeded} applies a brief non-lethal Poison effect
 * afterward for any prey flagged in the data-driven {@code toxic_prey} list. Also hunts
 * {@code alexsmobs:crimson_mosquito} — a {@code Monster} that never implements {@link
 * FlyingAnimal} at all, caught entirely by {@link #isAirborne}'s {@code !onGround()} fallback
 * (see that method's javadoc) rather than any species-specific code.
 */
public class FrogFlyHuntGoal extends Goal {

    private static final ResourceLocation FROG_ID = new ResourceLocation("minecraft", "frog");

    /** How far the frog actively searches for airborne prey. */
    private static final double SEARCH_RANGE = 8.0D;
    /** Give up the chase once the target drifts this much further than the search range. */
    private static final double MAX_CHASE_RANGE = SEARCH_RANGE * 1.5D;
    /** 3D tongue-strike distance — wider than vanilla's ground-only 1.75 blocks since the
     *  target is airborne and unreachable by pure pathfinding. */
    private static final double STRIKE_RANGE = 3.0D;
    private static final double MOVE_SPEED = 1.0D;
    private static final int PATH_RECALC_INTERVAL = 10;
    /** Ticks for the tongue to reach full extension — the catch fires exactly here, at the visual
     *  moment the tip reaches the target, instead of vanilla's slower 6/10-tick timing. */
    private static final int STRIKE_EXTEND_TICKS = 3;
    /** Ticks to snap back afterward. Total strike (6 ticks / 0.3s) is faster than vanilla's own
     *  10-tick ShootTongue animation, matching a real frog's near-instant tongue snap. */
    private static final int STRIKE_RETRACT_TICKS = 3;
    private static final int POST_MEAL_COOLDOWN_TICKS = 100;
    /** Clamp bounds (blocks) for the synced tongue-stretch length — see {@link #syncTongueAim()}. */
    private static final float MIN_TONGUE_REACH = 0.75F;
    private static final float MAX_TONGUE_REACH = (float) (STRIKE_RANGE + 1.0D);
    /** ~5s Poison I after eating toxic_prey — never lethal (vanilla Poison floors at 1 HP). */
    private static final int TOXIC_POISON_DURATION_TICKS = 100;
    private static final int TOXIC_POISON_AMPLIFIER = 0;

    private final Frog frog;

    @Nullable
    private LivingEntity target;
    private boolean striking;
    private int animTimer;
    private int recalcPathCooldown;
    private int mealCooldownUntil;

    public FrogFlyHuntGoal(Frog frog) {
        this.frog = frog;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (frog.tickCount < mealCooldownUntil) return false;
        if (frog.getPose() == Pose.USING_TONGUE) return false;
        // Never compete with the native tongue behaviour if it's already got a target.
        if (frog.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) return false;

        EcosystemSpec spec = EcosystemLoader.get(FROG_ID);
        if (spec == null || spec.airPrey.isEmpty()) return false;

        target = findTarget(spec);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        if (target == null) return false;
        // Once striking, the goal owns its own completion via finishStrike() — target is
        // intentionally killed mid-strike (see catchTarget()), and GoalSelector checks
        // canContinueToUse() the tick BEFORE tick() runs (goalCleanup phase), so bailing out here
        // the instant target.isAlive() goes false would cut the retract animation short and snap
        // the pose back one tick after the catch instead of finishing the strike naturally.
        if (striking) return true;
        if (isProtected(target)) return false;
        return target.isAlive() && frog.distanceToSqr(target) <= MAX_CHASE_RANGE * MAX_CHASE_RANGE;
    }

    @Override
    public void start() {
        striking = false;
        animTimer = 0;
        recalcPathCooldown = 0;
    }

    @Override
    public void stop() {
        // Covers canContinueToUse() ending the chase (target became protected / out of range).
        frog.getNavigation().stop();
        if (frog.getPose() == Pose.USING_TONGUE) {
            frog.setPose(Pose.STANDING);
        }
        if (frog instanceof IFrogTongueAim aim) {
            aim.nml$clearTongueAim();
        }
        target = null;
        striking = false;
    }

    @Override
    public void tick() {
        if (target == null) return;

        if (!striking) {
            if (isProtected(target)) {
                // armour/taming appeared mid-chase: abort (stop() clears the target)
                frog.getNavigation().stop();
                target = null;
                return;
            }
            frog.getLookControl().setLookAt(target, 30.0F, 30.0F);
            if (frog.distanceToSqr(target) <= STRIKE_RANGE * STRIKE_RANGE) {
                beginStrike();
            } else if (recalcPathCooldown <= 0) {
                recalcPathCooldown = PATH_RECALC_INTERVAL;
                frog.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), MOVE_SPEED);
            } else {
                recalcPathCooldown--;
            }
        } else {
            animTimer++;
            updateTongueProgress();
            if (animTimer == STRIKE_EXTEND_TICKS) {
                catchTarget();
            } else if (animTimer >= STRIKE_EXTEND_TICKS + STRIKE_RETRACT_TICKS) {
                finishStrike();
            }
        }
    }

    private void beginStrike() {
        striking = true;
        animTimer = 0;
        frog.getNavigation().stop();
        frog.setPose(Pose.USING_TONGUE);
        frog.level().playSound(null, frog, SoundEvents.FROG_TONGUE, SoundSource.NEUTRAL, 2.0F, 1.0F);
        syncTongueAim();
    }

    /**
     * Captures the strike's aim once, at the moment the tongue fires — like a real frog's tongue,
     * it snaps toward where the prey WAS rather than homing on it mid-flight. Uses the exact same
     * pitch/yaw formulas as vanilla's own {@code LookControl#getXRotD}/{@code #getYRotD} so
     * {@code FrogTongueAimModelMixin}'s sign conventions line up with how vanilla itself
     * interprets these angles.
     */
    private void syncTongueAim() {
        if (target == null || !(frog instanceof IFrogTongueAim aim)) return;
        double dx = target.getX() - frog.getX();
        double dz = target.getZ() - frog.getZ();
        double dy = target.getEyeY() - frog.getEyeY();
        double horizDist = Math.sqrt(dx * dx + dz * dz);
        float pitchDeg = (float) (-(Mth.atan2(dy, horizDist) * (180D / Math.PI)));
        float yawDeg = (float) (Mth.atan2(dz, dx) * (180D / Math.PI)) - 90.0F;
        float yawOffsetDeg = Mth.wrapDegrees(yawDeg - frog.yBodyRot);
        float distance = (float) Mth.clamp(Math.sqrt(dx * dx + dy * dy + dz * dz), MIN_TONGUE_REACH, MAX_TONGUE_REACH);
        aim.nml$setTongueAim(pitchDeg, yawOffsetDeg, distance);
        aim.nml$setTongueProgress(0.0F);
    }

    /** Reach-out over {@link #STRIKE_EXTEND_TICKS}, full extension exactly at the catch, then
     *  retract back over {@link #STRIKE_RETRACT_TICKS} — read client-side by
     *  {@code FrogTongueAimModelMixin} to lerp the tongue's length/rotation instead of snapping. */
    private void updateTongueProgress() {
        if (!(frog instanceof IFrogTongueAim aim)) return;
        float progress;
        if (animTimer <= STRIKE_EXTEND_TICKS) {
            progress = animTimer / (float) STRIKE_EXTEND_TICKS;
        } else {
            int retractTick = animTimer - STRIKE_EXTEND_TICKS;
            progress = 1.0F - Mth.clamp(retractTick / (float) STRIKE_RETRACT_TICKS, 0.0F, 1.0F);
        }
        aim.nml$setTongueProgress(progress);
    }

    private void finishStrike() {
        striking = false;
        if (frog.getPose() == Pose.USING_TONGUE) {
            frog.setPose(Pose.STANDING);
        }
        if (frog instanceof IFrogTongueAim aim) {
            aim.nml$clearTongueAim();
        }
        mealCooldownUntil = frog.tickCount + POST_MEAL_COOLDOWN_TICKS;
        target = null;
    }

    private void catchTarget() {
        if (target == null || !target.isAlive()) return;
        // Final protection recheck immediately before damage (armour/taming may have changed since targeting).
        if (isProtected(target)) return;
        EntityType<?> preyType = target.getType();
        frog.level().playSound(null, frog, SoundEvents.FROG_EAT, SoundSource.NEUTRAL, 2.0F, 1.0F);
        frog.doHurtTarget(target);
        // CAC dragonflies take normal frog-attributed damage only (vanilla death/loot events fire) and a
        // survivor is left alive; other prey keep the old forced removal.
        if (target.isAlive() && !isCritterDragonfly(target)) {
            target.remove(Entity.RemovalReason.KILLED);
        }
        applyToxicityIfNeeded(preyType);
    }

    /**
     * The frog has no learned aversion to chemically-defended prey (e.g. naturalist:firefly's
     * lucibufagin) — it eats it exactly like any other air_prey — but pays for it afterward with
     * a brief, non-lethal Poison tick (vanilla Poison never drops a mob below 1 HP). Species flagged
     * this way live in frog.json's toxic_prey list (see EcosystemSpec#isToxicPrey), not a hardcoded
     * check here, so any future toxic-prey/predator pairing reuses the same data-driven field.
     */
    private void applyToxicityIfNeeded(EntityType<?> preyType) {
        EcosystemSpec spec = EcosystemLoader.get(FROG_ID);
        if (spec == null || !spec.isToxicPrey(preyType)) return;
        frog.addEffect(new MobEffectInstance(MobEffects.POISON, TOXIC_POISON_DURATION_TICKS, TOXIC_POISON_AMPLIFIER));
    }

    private static boolean isProtected(LivingEntity e) {
        return EcosystemTameGuard.isProtectedPet(e) || EcosystemTameGuard.isArmouredCritterDragonfly(e);
    }

    private static boolean isCritterDragonfly(LivingEntity e) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && "crittersandcompanions".equals(id.getNamespace()) && "dragonfly".equals(id.getPath());
    }

    @Nullable
    private LivingEntity findTarget(EcosystemSpec spec) {
        AABB box = frog.getBoundingBox().inflate(SEARCH_RANGE);
        List<LivingEntity> candidates = frog.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !EcosystemTameGuard.isProtectedPet(e) && !EcosystemTameGuard.isArmouredCritterDragonfly(e) && spec.isAirPrey(e.getType()) && isAirborne(e));

        LivingEntity nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double distSq = frog.distanceToSqr(candidate);
            if (distSq < nearestDistSq) {
                nearestDistSq = distSq;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /**
     * True if the candidate is currently airborne. Prefers the {@link FlyingAnimal} interface
     * where implemented (alexsmobs:fly, naturalist:firefly, naturalist:butterfly all report
     * {@code isFlying()} directly), but falls back to {@code !onGround()} for air_prey species
     * that hover WITHOUT implementing that interface — naturalist:dragonfly (plain
     * {@code PathfinderMob}, no {@code FlyingAnimal}) and alexsmobs:hummingbird ({@code Animal},
     * no {@code FlyingAnimal}; its own native AI uses {@code !onGround()} as its internal
     * "is flying" check, confirmed by reading {@code EntityHummingbird.java}) would otherwise
     * NEVER match the old strict {@code instanceof FlyingAnimal} check and silently never get
     * hunted despite being listed in frog.json's air_prey — found 2026-07-15 while auditing
     * whether any other insects belonged in the list.
     */
    private static boolean isAirborne(LivingEntity entity) {
        if (entity instanceof FlyingAnimal fa) return fa.isFlying();
        return !entity.onGround();
    }
}
