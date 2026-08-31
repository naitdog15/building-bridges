package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.temog.notminelegacy.buildingbridges.client.debug.SleepDebugCommands;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Midday-siesta sleep for AM's {@link EntityRhinoceros}, adapted from Naturalist.
 *
 * <p><b>Important:</b> Naturalist's <i>rhino</i> has no sleep of its own — its
 * {@code SleepingAnimal} sleepers are the Bear, Lion and Snake. This goal is a faithful
 * adaptation of Naturalist's shared {@code SleepGoal} mechanics combined with the
 * <b>Lion's</b> {@code canSleep()} window (a large savanna mammal that rests through the hot
 * afternoon), applied to AM's Citadel-animated rhino.
 *
 * <h3>Sleep style — 50/50 standing vs lying</h3>
 * Rolled once in {@link #start()}: a standing doze (closed-eye texture only) or a lying/resting
 * pose (see {@code ModelRhinocerosSleepMixin}). Stored in the synced {@code sleepStanding} flag.
 *
 * <h3>Calves sleep only beside a sleeping parent</h3>
 * Adults sleep on the usual idle + daytime-window path. A calf, by contrast, <i>only</i> sleeps
 * while a nearby adult rhino is already asleep ({@link #hasNearbySleepingAdult()}) — it never naps
 * on its own and is not gated on the time-of-day window; it simply matches its dozing parent. The
 * instant that adult wakes or wanders beyond {@link #NEAR_PARENT_RANGE}, the cue disappears, so the
 * calf's sleep resets ({@link #canContinueToUse()} fails) and it goes back to following its parent.
 *
 * <h3>Light sleeper</h3>
 * A moving creature (footsteps ≈ sound) within {@link #SOUND_RADIUS} blocks — anything that
 * isn't another rhino and isn't creeping slowly — wakes the rhino ({@link #hasNearbyDisturbance()}
 * vetoes both {@code canUse} and {@code canContinueToUse}). An adult listens both around itself
 * AND around any calf napping nearby ({@link #NEAR_PARENT_RANGE}) — a threat that's gone quiet
 * right beside the baby shouldn't slip past just because the parent itself is undisturbed. When
 * the disturbance passes and the rhino has settled again, it returns to the siesta cycle. A slow,
 * sneaking approach stays under the noise threshold, so a careful player can pass a sleeping rhino.
 *
 * <h3>Combat wakes it — and keeps it awake</h3>
 * Being hurt, or a calf of its own being hurt or actively defended nearby, sets a wake lock
 * ({@link IRhinocerosBridge#WAKE_LOCK_TICKS}, see {@code AMRhinocerosCalfHurtEvents} and
 * {@code AMRhinocerosCalfDefenseGoal}) checked by {@link #isRestable()} — this "resets the sleep
 * cycle" so the rhino doesn't doze back off the instant the disturbance/target clears.
 *
 * <h3>Staying put</h3>
 * {@link #tick()} re-pins navigation/move-control and zeroes horizontal drift every tick (the
 * goal {@link #requiresUpdateEveryTick() ticks every tick}), so a sleeping rhino doesn't wander.
 * AM's goal-independent ambient animations (ear-flick / eat-grass, queued in the entity's own
 * {@code tick()}) are separately suppressed by {@code AMRhinocerosBridgeMixin} while asleep.
 */
public class AMRhinocerosSleepGoal extends Goal {

    private static final long   SIESTA_START     = 6000L;    // Lion's window (afternoon)
    private static final long   SIESTA_END       = 13000L;
    private static final double NEAR_PARENT_RANGE = 8.0D;     // calf curls up within this of a sleeping adult
    private static final double SOUND_RADIUS      = 3.0D;     // light-sleeper wake radius
    private static final double MOVE_NOISE_SQ     = 0.0025D;  // (~0.05 b/tick)² — below this = "quiet" (e.g. sneaking)

    private final EntityRhinoceros rhino;
    private final IRhinocerosBridge bridge;
    // Resolved once (mirrors AMRhinocerosCalfShelterGoal's identical field) so the light-sleeper
    // check below can look up this rhino's ecosystem spec without re-deriving the registry key
    // every tick — the goal requires an every-tick update (see requiresUpdateEveryTick()).
    private final ResourceLocation rhinoTypeId;

    // The spot the rhino lay down on — it is pinned here so it can't drift while asleep.
    private double sleepX;
    private double sleepY;
    private double sleepZ;

    public AMRhinocerosSleepGoal(EntityRhinoceros rhino) {
        this.rhino = rhino;
        this.bridge = (IRhinocerosBridge) rhino;
        this.rhinoTypeId = ForgeRegistries.ENTITY_TYPES.getKey(rhino.getType());
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** Safe to be asleep right now, ignoring time-of-day (shared by adult siesta + calf-near-parent). */
    private boolean isRestable() {
        if (bridge.buildingbridges$hasWakeLock()) return false;            // recently disturbed → sleep cycle reset, stay awake
        if (rhino.getTarget() != null) return false;                       // in combat → awake
        if (bridge.buildingbridges$isCharging()
                || bridge.buildingbridges$isPreparing()
                || bridge.buildingbridges$isStunned()) return false;
        return rhino.onGround() && !rhino.isInWaterOrBubble();              // not mid-jump / swimming
    }

    /** Lion-faithful adult siesta: restable, dry, and inside the midday window. */
    private boolean canSleep() {
        if (!isRestable()) return false;
        if (rhino.level().isRainingAt(rhino.blockPosition())) return false; // don't nap in the rain
        long dayTime = rhino.level().getDayTime() % 24000L;                 // %24000: recur daily
        return dayTime > SIESTA_START && dayTime < SIESTA_END;
    }

    /** The {@code /sleep} debug command stamped a forced-sleep deadline into persistent data. */
    private boolean isForcedSleep() {
        return rhino.getPersistentData().getLong(SleepDebugCommands.FORCE_SLEEP_KEY)
                > rhino.level().getGameTime();
    }

    /** The {@code /wake} debug command stamped a forced-wake deadline — overrides everything, incl. the natural cycle. */
    private boolean isForcedWake() {
        return rhino.getPersistentData().getLong(SleepDebugCommands.FORCE_WAKE_KEY)
                > rhino.level().getGameTime();
    }

    /** True if an adult rhino within {@link #NEAR_PARENT_RANGE} is already asleep (calf cue). */
    private boolean hasNearbySleepingAdult() {
        List<EntityRhinoceros> adults = rhino.level().getEntitiesOfClass(
                EntityRhinoceros.class,
                rhino.getBoundingBox().inflate(NEAR_PARENT_RANGE),
                other -> other != rhino
                        && !other.isBaby()
                        && ((IRhinocerosBridge) other).buildingbridges$isSleeping());
        return !adults.isEmpty();
    }

    /**
     * Light-sleeper cue: any non-rhino creature moving above the noise threshold within
     * {@link #SOUND_RADIUS} blocks — of the rhino itself, or (for an adult) of any calf
     * napping nearby ({@link #NEAR_PARENT_RANGE}, the same cue radius a calf uses to nap beside
     * its parent). Herd-mates (other rhinos) never spook each other, and a slow/sneaking mover
     * stays under {@link #MOVE_NOISE_SQ}.
     *
     * <p>The ecosystem spec is resolved ONCE here (not inside {@link #hasMovementNoiseNear}) and
     * threaded through to every scan this call makes — this goal ticks every tick
     * ({@link #requiresUpdateEveryTick()}) and {@code hasMovementNoiseNear} runs once for the
     * rhino itself plus once per napping calf, so re-deriving the spec per-candidate would be a
     * redundant map lookup on every one of those calls, every tick.
     */
    private boolean hasNearbyDisturbance() {
        EcosystemSpec spec = rhinoTypeId != null ? EcosystemLoader.get(rhinoTypeId) : null;
        if (hasMovementNoiseNear(rhino, spec)) return true;
        if (!rhino.isBaby()) {
            for (EntityRhinoceros calf : nearbySleepingCueCalves()) {
                if (hasMovementNoiseNear(calf, spec)) return true;
            }
        }
        return false;
    }

    /**
     * Any non-rhino creature moving above {@link #MOVE_NOISE_SQ} within {@link #SOUND_RADIUS} of
     * {@code center}, excluding this rhino's documented symbiotes (rhinoceros.json's
     * sparrow/finch/crow — oxpecker-style groomers): their own hops/wingbeats while perched are
     * plenty of "movement" but aren't a threat worth waking a light sleeper for. {@code spec} is
     * passed in already-resolved by {@link #hasNearbyDisturbance()} rather than looked up here.
     */
    private boolean hasMovementNoiseNear(EntityRhinoceros center, EcosystemSpec spec) {
        List<LivingEntity> noisy = center.level().getEntitiesOfClass(
                LivingEntity.class,
                center.getBoundingBox().inflate(SOUND_RADIUS),
                e -> e != rhino
                        && !(e instanceof EntityRhinoceros)
                        && !(spec != null && spec.isSymbiote(e.getType()))
                        && e.getDeltaMovement().horizontalDistanceSqr() > MOVE_NOISE_SQ);
        return !noisy.isEmpty();
    }

    /** Baby rhinos napping within {@link #NEAR_PARENT_RANGE} of this (adult) rhino. */
    private List<EntityRhinoceros> nearbySleepingCueCalves() {
        return rhino.level().getEntitiesOfClass(
                EntityRhinoceros.class,
                rhino.getBoundingBox().inflate(NEAR_PARENT_RANGE),
                other -> other != rhino && other.isBaby());
    }

    @Override
    public boolean canUse() {
        if (isForcedWake()) return false;              // /wake keeps it awake through the natural window
        // Forced sleep (via /sleep) bypasses the idle + time-of-day gate, but still respects
        // combat (isRestable) and the light-sleeper wake so it can be tested/observed.
        if (isForcedSleep()) return isRestable() && !hasNearbyDisturbance();
        boolean wantsSleep;
        if (rhino.isBaby()) {
            // Calves NEVER nap on their own — they doze only while an adult is already asleep within
            // NEAR_PARENT_RANGE (their parent). No idle/time-of-day gate: the calf simply matches its
            // sleeping parent. When that adult wakes or wanders off the cue drops and the calf wakes
            // (see canContinueToUse), returning to the native follow-parent behaviour.
            wantsSleep = isRestable() && hasNearbySleepingAdult();
        } else {
            // Naturalist's SleepGoal gate: no active movement input, then canSleep or already asleep.
            if (rhino.xxa != 0.0F || rhino.yya != 0.0F || rhino.zza != 0.0F) return false;
            wantsSleep = canSleep() || bridge.buildingbridges$isSleeping();
        }
        // Light sleeper: only nod off if nothing noisy is right next to it (scan last — cheap gates first).
        return wantsSleep && !hasNearbyDisturbance();
    }

    @Override
    public boolean canContinueToUse() {
        if (isForcedWake()) return false;              // /wake overrides everything
        if (hasNearbyDisturbance()) return false;      // a nearby sound wakes it (even when forced)
        if (isForcedSleep()) return isRestable();      // /sleep holds it asleep past the natural window
        if (rhino.isBaby()) {
            // Stay asleep ONLY while the parent is still sleeping nearby. Parent wakes or walks off
            // (hasNearbySleepingAdult() drops) → the calf's sleep cycle resets and it follows again.
            return isRestable() && hasNearbySleepingAdult();
        }
        return canSleep();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;                                   // re-pin every tick so it never drifts
    }

    @Override
    public void start() {
        bridge.buildingbridges$setSleeping(true);
        // Roll the sleep style once per sleep: ~50% standing doze, ~50% lying/resting.
        bridge.buildingbridges$setSleepStanding(rhino.getRandom().nextBoolean());
        this.sleepX = rhino.getX();
        this.sleepY = rhino.getY();
        this.sleepZ = rhino.getZ();
        rhino.setJumping(false);
        rhino.getNavigation().stop();
        rhino.getMoveControl().setWantedPosition(sleepX, sleepY, sleepZ, 0.0);
    }

    @Override
    public void tick() {
        // Hold the rhino firmly on its sleep spot — AM's wander / native pathing must not move it.
        rhino.setJumping(false);
        rhino.getNavigation().stop();
        rhino.getMoveControl().setWantedPosition(sleepX, sleepY, sleepZ, 0.0);
        Vec3 dm = rhino.getDeltaMovement();
        if (dm.x * dm.x + dm.z * dm.z > 1.0E-4D) {
            rhino.setDeltaMovement(0.0D, dm.y, 0.0D);   // kill horizontal drift, keep gravity
        }
    }

    @Override
    public void stop() {
        bridge.buildingbridges$setSleeping(false);
    }
}
