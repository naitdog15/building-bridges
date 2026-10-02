package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import com.github.alexthe666.alexsmobs.misc.AMSoundRegistry;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;

/**
 * Non-lethal flock harassment ("mobbing") of a {@code mobbing_targets}-listed species, driven
 * by {@code data/buildingbridges/ecosystem/crow.json}. Crows in the wild really do this — a
 * flock will dive-bomb and scold a bird of prey, a cat, or a snake to drive it out of the
 * territory without ever actually fighting it to the death.
 *
 * <p><b>Why this can't be the native {@code CrowAIMelee} goal with the damage stripped out.</b>
 * {@code CrowAIMelee} is unconditionally lethal: it fires whenever {@code crow.getTarget() !=
 * null} and ends every dive with a real {@code target.hurt(...)} call (1 damage, 4 to undead).
 * There is otherwise zero native harassment/flock behaviour on {@code EntityCrow} — no
 * {@code NearestAttackableTargetGoal} against any hostile-type list exists at all, only
 * self/owner-defense target goals. So this goal never touches {@code crow.setTarget(...)} and
 * bails the instant a real target exists, rather than trying to reuse or gate the melee goal.
 *
 * <p><b>Goal shape.</b> Plain {@link Goal} (not a {@code TargetGoal} — this never sets a real
 * combat target) flagged {@link Flag#MOVE} only, matching AM's own {@code AIScatter}/
 * {@code AIWalkIdle}. Registered at goalSelector priority 5 — STRICTLY below AIScatter's 4,
 * because equal priorities can never preempt a running goal (vanilla
 * {@code WrappedGoal.canBeReplacedBy} requires strictly lower priority): only from a lower
 * bucket can genuine predator-fleeing interrupt a mobbing pass already in flight.
 * {@code SitWhenOrderedToGoal} (priority 1, also MOVE-flagged) likewise strictly outranks and
 * interrupts it the instant an owner commands a sit. {@code CrowAIMelee}
 * itself declares no flags at all, so flag arbitration can never stop it colliding with this
 * goal's own {@code setWantedPosition} calls — the explicit {@code getTarget() == null} gate in
 * {@link #canUse()} (re-checked every tick in {@link #canContinueToUse()}) is the only thing
 * standing between a mobbing swoop and a real combat dive, and must never be dropped.
 *
 * <p><b>Flock gate.</b> {@code crow.json}'s own doc note is "lone crow flees, flock harasses" —
 * {@code minecraft:cat} and {@code minecraft:fox} deliberately appear in both {@code fears} and
 * {@code mobbing_targets}, and the flock-size check below is what disambiguates which behaviour
 * fires for a given individual. A solitary crow that stumbles on a cat should still be able to
 * flee via whatever fear-response goal exists for it; only once at least one other wild crow is
 * nearby does harassment make sense. Deliberately does NOT do any inter-crow signalling to make
 * a flock "join in" together — every wild crow within its own scan independently notices the same
 * target and starts its own goal instance, exactly how {@code AIScatter} already produces
 * emergent group-fleeing with zero messaging between crows. That keeps this goal self-contained
 * and avoids inventing new shared-state plumbing (the only precedent for that,
 * {@code IElephantBridge}'s {@code bb$socialDrinkHint}, is elephant-specific and not reusable here).
 *
 * <p><b>Movement.</b> {@code EntityCrow.tick()} automatically swaps both {@code moveControl} and
 * {@code navigation} off the single synced {@code FLYING} boolean — every native flight goal
 * drives movement exclusively via {@code crow.setFlying(true)} +
 * {@code crow.getMoveControl().setWantedPosition(x, y, z, speed)} and never touches navigation
 * directly while airborne. This goal follows that convention throughout; using
 * {@code crow.getNavigation().moveTo(...)} while flying would fight the native
 * {@code DirectPathNavigator} hand-off and produce visibly broken movement.
 *
 * <p><b>Phase machine</b> — {@code APPROACH} (close to within striking range of a per-instance
 * offset point around the target, so several mobbing crows spread out instead of stacking on one
 * spot) → {@code SWOOP} (dive at the target's eye height, playing the scold-caw cue on entry) →
 * {@code NIP} (a single {@code crow.peck()} — animation only, {@code target.hurt(...)} is never
 * called) → {@code BREAK_OFF} (climb away using the same {@code getBlockInViewAway}/
 * {@code getBlockGrounding} helpers AM's own flee goals use). Reaching (or timing out on)
 * {@code BREAK_OFF} ends the goal outright; the goal system then leaves it alone until
 * {@link #cooldownUntil} elapses, mirroring how {@code AIAvoidPumpkins} gates its own re-trigger
 * with a plain tick-counter field rather than a fourth "cooldown" phase that would have to keep
 * ticking (and re-satisfying flag arbitration) for no reason.
 *
 * <p><b>Sound.</b> AM ships only {@code CROW_IDLE} (ambient) and {@code CROW_HURT} (reused for
 * hurt+death) for this entity — there is no dedicated alarm/scold sample in source. Re-pitching
 * {@code CROW_IDLE} up (1.3–1.6×) on swoop entry is the closest available approximation to an
 * angry scolding caw.
 */
public class AMCrowMobbingGoal extends Goal {

    private enum Phase { APPROACH, SWOOP, NIP, BREAK_OFF }

    private static final double FLOCK_GATE_RADIUS_SQ   = 16.0 * 16.0;
    private static final double TARGET_SCAN_RADIUS_SQ   = 14.0 * 14.0;
    private static final double APPROACH_ARRIVE_DIST_SQ = 6.0 * 6.0;
    private static final double SWOOP_NIP_DIST_SQ        = 1.5 * 1.5;
    private static final double BREAK_OFF_ARRIVE_DIST_SQ = 2.0 * 2.0;
    private static final double GIVE_UP_DIST             = 20.0;

    private static final float APPROACH_SPEED  = 1.0F;
    private static final float SWOOP_SPEED     = 1.3F;
    private static final float BREAK_OFF_SPEED = 1.0F;

    private static final int BREAK_OFF_TIMEOUT_TICKS = 100;
    private static final int OVERALL_TIMEOUT_TICKS   = 600;
    private static final int COOLDOWN_MIN_TICKS      = 200;
    private static final int COOLDOWN_RANGE_TICKS    = 200; // + min = 200-400 total

    private final EntityCrow crow;
    @Nullable
    private final ResourceLocation crowTypeId;

    @Nullable
    private LivingEntity target;
    private Phase phase = Phase.APPROACH;
    private int ticksInPhase;
    private int totalTicks;
    private boolean playedSwoopCue;
    @Nullable
    private Vec3 breakOffTarget;

    /** Per-instance spread offset so multiple mobbing crows don't converge on one point. */
    private double approachAngle;
    private double approachRadius;

    /** Server-only re-trigger gate, compared against {@code crow.tickCount} (AIAvoidPumpkins pattern). */
    private int cooldownUntil;

    public AMCrowMobbingGoal(EntityCrow crow) {
        this.crow = crow;
        this.crowTypeId = ForgeRegistries.ENTITY_TYPES.getKey(crow.getType());
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Re-fetched every call (never cached) so a datapack reload of crow.json applies live. */
    @Nullable
    private EcosystemSpec spec() {
        return crowTypeId != null ? EcosystemLoader.get(crowTypeId) : null;
    }

    @Override
    public boolean canUse() {
        // Hard gates shared with (or defensive-copied from) AM's own native goals — see class
        // doc for why getTarget() == null is the one that must never be relaxed. isInLove() is
        // load-bearing too: EntityCrow.tick() forces setFlying(false) while in love, which
        // this goal's per-tick setFlying(true) would fight in a visible flap-war.
        if (crow.isTame() || crow.isSitting() || crow.isPassenger() || crow.isInLove()) return false;
        if (crow.getCommand() == 1) return false;
        if (crow.getTarget() != null && crow.getTarget().isAlive()) return false;
        if (crow.tickCount < cooldownUntil) return false;

        // Throttle the two area scans below to ~2/sec — canUse() is re-evaluated every tick
        // while the goal is idle, and an unthrottled double getEntitiesOfClass per crow per
        // tick is real cost (vanilla NearestAttackableTargetGoal's randomInterval idiom).
        if (crow.tickCount % 10 != 0) return false;

        if (!(crow.level() instanceof ServerLevel serverLevel)) return false;

        EcosystemSpec spec = spec();
        if (spec == null || spec.mobbingTargets.isEmpty()) return false;

        // Flock gate: "lone crow flees, flock harasses" (crow.json's own doc). Cheapest correct
        // disambiguator for the fears/mobbing_targets double-listed species (cat, fox) — see
        // class doc.
        if (!hasNearbyWildCrow(serverLevel)) return false;

        LivingEntity found = findNearestMobbingTarget(serverLevel, spec);
        if (found == null) return false;

        this.target = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (target == null || !target.isAlive()) return false;
        if (crow.isTame() || crow.isSitting() || crow.isPassenger() || crow.isInLove()) return false;
        if (crow.getTarget() != null && crow.getTarget().isAlive()) return false;
        if (crow.distanceTo(target) > GIVE_UP_DIST) return false;
        if (totalTicks > OVERALL_TIMEOUT_TICKS) return false;
        // BREAK_OFF has no further transition — reaching (or timing out on) it ends the goal
        // rather than looping into a distinct "COOLDOWN" phase (see class doc).
        return !(phase == Phase.BREAK_OFF && breakOffTarget == null && ticksInPhase > 0);
    }

    @Override
    public void start() {
        phase = Phase.APPROACH;
        ticksInPhase = 0;
        totalTicks = 0;
        playedSwoopCue = false;
        breakOffTarget = null;
        approachAngle = crow.getRandom().nextDouble() * Math.PI * 2.0;
        approachRadius = 4.0 + crow.getRandom().nextDouble() * 3.0; // 4-7 blocks
        crow.setFlying(true);
    }

    @Override
    public void stop() {
        // Per-crow re-trigger gate — the goal itself never "waits out" a cooldown phase; it
        // simply won't pass canUse() again until this elapses (AIAvoidPumpkins' own pattern).
        cooldownUntil = crow.tickCount + COOLDOWN_MIN_TICKS + crow.getRandom().nextInt(COOLDOWN_RANGE_TICKS);
        target = null;
        breakOffTarget = null;
        phase = Phase.APPROACH;
        ticksInPhase = 0;
        // Defensive parity with CrowAIMelee.stop(): only cut flight if already grounded, never
        // yank a still-airborne crow out of the sky mid-goal-handoff.
        if (crow.onGround()) {
            crow.setFlying(false);
        }
    }

    @Override
    public void tick() {
        totalTicks++;
        if (target == null) return;
        crow.setFlying(true);

        switch (phase) {
            case APPROACH -> tickApproach();
            case SWOOP    -> tickSwoop();
            case NIP      -> tickNip();
            case BREAK_OFF -> tickBreakOff();
        }
        ticksInPhase++;
    }

    private void tickApproach() {
        Vec3 dest = approachPoint();
        crow.getMoveControl().setWantedPosition(dest.x(), dest.y(), dest.z(), APPROACH_SPEED);
        if (crow.distanceToSqr(dest) < APPROACH_ARRIVE_DIST_SQ) {
            enterPhase(Phase.SWOOP);
        }
    }

    private void tickSwoop() {
        if (!playedSwoopCue) {
            playedSwoopCue = true;
            // Re-pitched CROW_IDLE as the scold-caw approximation — see class doc; AM ships no
            // dedicated alarm sample for this entity.
            float pitch = 1.3F + crow.getRandom().nextFloat() * 0.3F;
            crow.playSound(AMSoundRegistry.CROW_IDLE.get(), 1.0F, pitch);
        }
        LivingEntity t = target;
        if (t == null) return;
        crow.getMoveControl().setWantedPosition(t.getX(), t.getEyeY(), t.getZ(), SWOOP_SPEED);
        if (crow.distanceToSqr(t.getX(), t.getEyeY(), t.getZ()) < SWOOP_NIP_DIST_SQ) {
            enterPhase(Phase.NIP);
        }
    }

    private void tickNip() {
        // Animation-only scare — target.hurt(...) is deliberately never called here (see class
        // doc's CrowAIMelee comparison).
        crow.peck();
        enterPhase(Phase.BREAK_OFF);
    }

    private void tickBreakOff() {
        if (breakOffTarget == null) {
            LivingEntity t = target;
            Vec3 away = t != null ? crow.getBlockInViewAway(t.position(), 0) : null;
            if (away == null && t != null) {
                away = crow.getBlockGrounding(t.position());
            }
            if (away == null) {
                // Both native helpers refused (blocked line of sight / no ground found nearby) —
                // nothing sensible left to fly toward, end the goal here rather than stall.
                breakOffTarget = null;
                ticksInPhase = BREAK_OFF_TIMEOUT_TICKS + 1;
                return;
            }
            breakOffTarget = away;
        }
        crow.getMoveControl().setWantedPosition(breakOffTarget.x(), breakOffTarget.y(), breakOffTarget.z(), BREAK_OFF_SPEED);
        if (crow.distanceToSqr(breakOffTarget) < BREAK_OFF_ARRIVE_DIST_SQ || ticksInPhase > BREAK_OFF_TIMEOUT_TICKS) {
            // Reaching (or timing out on) the break-off point is the natural end of a mobbing
            // pass; canContinueToUse() sees breakOffTarget == null-after-arrival is NOT what gates
            // this — we simply let stop() land right after via the ticksInPhase check there.
            breakOffTarget = null;
        }
    }

    private void enterPhase(Phase next) {
        phase = next;
        ticksInPhase = 0;
    }

    private Vec3 approachPoint() {
        LivingEntity t = target;
        if (t == null) return crow.position();
        double x = t.getX() + approachRadius * Math.sin(approachAngle);
        double z = t.getZ() + approachRadius * Math.cos(approachAngle);
        double y = t.getY() + 2.0;
        return new Vec3(x, y, z);
    }

    /**
     * True if at least one other WILD (untamed) crow is within {@link #FLOCK_GATE_RADIUS_SQ} —
     * the disambiguator between fleeing (solo) and mobbing (flock). See class doc.
     */
    private boolean hasNearbyWildCrow(ServerLevel level) {
        List<EntityCrow> others = level.getEntitiesOfClass(EntityCrow.class,
                crow.getBoundingBox().inflate(16.0),
                other -> other != crow && other.isAlive() && !other.isTame());
        for (EntityCrow other : others) {
            if (crow.distanceToSqr(other) <= FLOCK_GATE_RADIUS_SQ) return true;
        }
        return false;
    }

    /** Nearest alive entity whose type is in {@code spec.mobbingTargets} within scan range. */
    @Nullable
    private LivingEntity findNearestMobbingTarget(ServerLevel level, EcosystemSpec spec) {
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
                crow.getBoundingBox().inflate(14.0),
                e -> e != crow && e.isAlive() && !EcosystemTameGuard.isProtectedPet(e) && spec.isMobbingTarget(e.getType()));

        LivingEntity nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = crow.distanceToSqr(e);
            if (d < nearestDistSq && d <= TARGET_SCAN_RADIUS_SQ) {
                nearestDistSq = d;
                nearest = e;
            }
        }
        return nearest;
    }
}
