package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.CacSleepSync;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepCatalog;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.SleepFacingLock;
import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.SleepSoundPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Generic, data-driven sleep cycle (FX-33 section 6). Reads the live {@link EcosystemSpec.SleepCycle} of
 * the mob's registry type at every decision boundary, so a datapack reload or a config edit takes effect
 * without a respawn. Mod-import-free: no CAC, GeckoLib or client imports (the CAC specifics reach this
 * goal only through {@link EcosystemSleepVisualSupport}, {@link CacSleepSync}, {@link SleepSoundPlayer}
 * and the optional {@code speciesBusy} predicate supplied by the attach site).
 *
 * <p>Phases: {@code IDLE} - {@code SEEKING} (walk or fly to a sampled shelter cell) - {@code LANDING}
 * (arrived, or resting in place: wait until grounded; flyers with no gravity are pulled down) -
 * {@code RESTING} (visual, client sync and sounds on) - back to {@code IDLE}. The visual, the client sync
 * ({@link CacSleepSync#set}) and the sound player are switched on together when RESTING begins and off
 * together on every wake or cancel path, independent of the profile's {@code visual} value
 * ({@code none} only suppresses the pose write). While RESTING the facing is held by {@link SleepFacingLock}
 * (config {@code holdFacingWhileAsleep}); every path that switches the state off releases it.
 *
 * <p>Medium: the shelter's {@code water_mode} picks {@code land} (a mob in water never enters and is
 * woken by water), {@code water} (aquatic: needs water) or {@code either} (rests on land, or floating at
 * the surface when already in water; not woken by water, only by running out of air while submerged).
 *
 * <p>Cost control: {@code canUse} self-throttles to one real evaluation per 20 game ticks per mob; the
 * shelter search (at most {@value #SAMPLE_COLUMNS} random columns, no cube scan) needs a permit from
 * {@link SleepScanBudget}; a failed search locks the mob out for {@value #RETRY_LOCK_TICKS} ticks while
 * resting mobs run entity queries on fixed cadences (player/noise 10, fear 20, weather/spot 40).
 *
 * <p>Wake policy: schedule end, damage, combat target, feared entity, player proximity, noise, rain,
 * thunder and water loss per the profile triggers (schedule end and damage are always active), plus
 * structural reasons (tamed, leashed, passenger, in love, species busy, fire, drowning, moved away,
 * unsafe spot) that apply to every profile. A wake never sets or clears a target.
 */
public class EcosystemSleepGoal extends Goal {

    private enum Phase { IDLE, SEEKING, LANDING, RESTING, DONE }

    private static final int POLL_INTERVAL = 20;
    private static final int SAMPLE_COLUMNS = 6;
    private static final int RETRY_LOCK_TICKS = 100;
    private static final int REPATH_TICKS = 40;
    private static final int LANDING_TIMEOUT_TICKS = 120;
    /** An entry needs at least this many ticks of the window left, otherwise it would wake at once. */
    private static final int MIN_WINDOW_REMAINING = 100;
    private static final int RECENT_HURT_TICKS = 100;
    /** Wake lock after the goal was pre-empted (higher-priority goal) while asleep: stops flapping. */
    private static final int PREEMPT_LOCK_TICKS = 100;
    private static final int SHELTER_PATH_TRIES = 2;
    /** Native dragonfly sit pull per tick (DragonflyEntity customServerAiStep, dev tree). */
    private static final double DESCENT_PULL = 0.16D;
    private static final double MAX_DESCENT = 0.5D;
    private static final double ARRIVE_HORIZONTAL_SQR = 1.5D * 1.5D;
    private static final double ARRIVE_VERTICAL = 2.0D;
    private static final double CONTACT_RADIUS = 1.5D;
    /** Land rest: HORIZONTAL displacement limit (squared). */
    private static final double MOVED_LAND_SQR = 1.5D * 1.5D;
    /** Land rest: fell more than this below the rest point (same as the old 3D limit for a pure drop). */
    private static final double MOVED_LAND_DROP = 1.5D;
    /** Land rest: lifted more than this above the rest point (the old separate dy limit; tolerates a hop apex). */
    private static final double MOVED_LAND_RISE = 2.0D;
    private static final double MOVED_WATER_SQR = 3.0D * 3.0D;
    private static final double SEEK_SPEED = 1.0D;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private final PathfinderMob mob;
    @Nullable
    private final Predicate<Mob> speciesBusy;
    @Nullable
    private final ResourceLocation typeId;
    private final String idString;

    private Phase phase = Phase.IDLE;

    // decision-boundary locks (game time)
    private boolean staggered;
    private long nextPollTick;
    private long wakeLockUntil;
    private long retryUntil;

    // plan produced by canUse, consumed by start
    @Nullable
    private BlockPos pendingTarget;
    private boolean pendingInPlace;
    private long pendingTick;

    // run state
    @Nullable
    private BlockPos target;
    private long seekStartTick;
    private long lastRepathTick;
    private long landingStartTick;
    private int ticksActive;
    private Vec3 restPos = Vec3.ZERO;
    private boolean restInWater;
    private long restDeadline;
    private boolean restHadCover;
    private float lastHealth;
    private int lastHurtStamp;

    // outcome flags
    private boolean ending;
    private boolean endedByWake;
    private boolean asleepApplied;
    private boolean visualApplied;
    @Nullable
    private SleepSoundPlayer.State soundState;
    @Nullable
    private EcosystemSpec.SleepCycle activeCycle;

    // diagnostics only (see debugReason())
    private String debugReason = "";
    private String wakeReason = "";
    private String lastDisturber = "";

    /** A feared entity or player whose wake radius a shelter cell must stay outside of. */
    private record Danger(double x, double y, double z, double radius) {}

    private record Candidate(BlockPos pos, double score) {}

    /**
     * True for the Alex's Mobs / Naturalist mobs this goal drives ({@link NativeSleepCatalog} GOAL rows: Naturalist
     * deer and lizard): their switches live in {@code AmNatSleepConfig}. False for every CAC mob (unchanged).
     */
    private final boolean amNatSleeper;
    /**
     * A pre-emption by a higher-priority goal while asleep (a native flee/avoid goal) counts as a wake: wake sound
     * and the profile's wake lock instead of the silent stop and the short anti-flap lock. Off for CAC (unchanged).
     */
    private final boolean preemptCountsAsWake;

    public EcosystemSleepGoal(PathfinderMob mob, @Nullable Predicate<Mob> speciesBusy) {
        this(mob, speciesBusy, false);
    }

    public EcosystemSleepGoal(PathfinderMob mob, @Nullable Predicate<Mob> speciesBusy, boolean preemptCountsAsWake) {
        this.mob = mob;
        this.speciesBusy = speciesBusy;
        this.preemptCountsAsWake = preemptCountsAsWake;
        this.typeId = ForgeRegistries.ENTITY_TYPES.getKey(mob.getType());
        this.idString = this.typeId == null ? "" : this.typeId.toString();
        this.amNatSleeper = NativeSleepCatalog.isGoalDriven(this.idString);
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
    }

    // ------------------------------------------------------------------ //
    //  Live data                                                           //
    // ------------------------------------------------------------------ //

    @Nullable
    private EcosystemSpec liveSpec() {
        return typeId == null ? null : EcosystemLoader.get(typeId);
    }

    private boolean configAllows() {
        if (amNatSleeper) {
            return AmNatSleepConfig.sleepCyclesEnabled() && !AmNatSleepConfig.sleepDisabledMobs().contains(idString);
        }
        return CrittersBridgeConfig.sleepEnabled() && !CrittersBridgeConfig.sleepDisabledMobs().contains(idString);
    }

    private boolean tameBlocked() {
        return EcosystemTameGuard.mustNotAct(mob)
                || (mob instanceof TamableAnimal t && (t.isTame() || t.isOrderedToSit()));
    }

    // ------------------------------------------------------------------ //
    //  Goal contract                                                       //
    // ------------------------------------------------------------------ //

    // UNVERIFIED-F: vanilla Mob.serverAiStep runs the full goal selector (canUse/canContinueToUse) only every
    // second tick and ticks running goals on the other ticks only when they ask for it. Resting wants the
    // cheap checks and the dragonfly pull every tick.
    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        if (!(mob.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = level.getGameTime();
        if (!staggered) {
            // Lazy stagger: nextPollTick is compared with game time, so it can only be set here.
            staggered = true;
            nextPollTick = now + Math.floorMod(mob.getId(), POLL_INTERVAL);
            return false;
        }
        if (now < nextPollTick) {
            return false;
        }
        nextPollTick = now + POLL_INTERVAL;
        pendingTarget = null;
        pendingInPlace = false;

        if (!mob.isAlive()) {
            return no("dead");
        }
        if (now < wakeLockUntil) {
            return no("wake_lock");
        }
        if (now < retryUntil) {
            return no("retry_lock");
        }
        if (!configAllows()) {
            return no("config_off");
        }
        EcosystemSpec spec = liveSpec();
        EcosystemSpec.SleepCycle cycle = spec == null ? null : spec.sleepCycle;
        if (cycle == null) {
            return no("no_profile");
        }
        if (tameBlocked()) {
            return no("tame");
        }
        // fixed-time dimensions never match a window (UNVERIFIED-F: DimensionType.hasFixedTime), unless the profile
        // opts into the game-time clock (use_game_time_when_fixed)
        long clock = sleepClock(level, cycle);
        if (clock < 0L) {
            return no("fixed_time");
        }
        long[] w = windowTimes(cycle, clock);
        if (w == null || w[1] < MIN_WINDOW_REMAINING || w[0] < entryJitter(cycle)) {
            return no("window");
        }
        if (isBusy()) {
            return no("busy:" + busyReason());
        }
        EcosystemSpec.Shelter shelter = cycle.shelter;
        boolean inWater = mob.isInWater();
        if (shelter.isWaterOnly() ? !inWater : (shelter.isLandOnly() && inWater)) {
            return no("medium"); // aquatic mobs must be in water, land mobs must be dry; 'either' accepts both
        }
        if (shelter.isEither() && inWater && mob.isUnderWater()) {
            return no("submerged"); // a floater rests at the surface, never submerged (the air-supply wake would end it at once)
        }
        if (!shelter.isWaterOnly() && !inWater && !mob.onGround() && !isFlyer()) {
            return no("airborne"); // falling or jumping land mob
        }
        // Rain at the current spot only blocks entry when the mob cannot move to cover.
        boolean mayRelocate = shelter.requireCover && !EcosystemSpec.Shelter.STRATEGY_IN_PLACE.equals(shelter.strategy);
        if (!mayRelocate && weatherWakes(level, cycle, mob.blockPosition())) {
            return no("weather");
        }
        if (playerNoiseDisturbance(level, spec, cycle) || fearDisturbance(level, spec, cycle)) {
            return no(lastDisturber); // "player", "noise:<id>", "fear:<id>"
        }

        if (EcosystemSpec.Shelter.STRATEGY_IN_PLACE.equals(shelter.strategy)) {
            if (!inPlaceSafe(level, cycle)) {
                return no("spot_unsafe");
            }
            pendingInPlace = true;
            debugReason = "enter_in_place";
            return true;
        }
        if (!SleepScanBudget.tryAcquire(level)) {
            return no("scan_budget"); // no permit this tick; the next poll tries again
        }
        BlockPos found = findShelter(level, spec, cycle);
        if (found != null) {
            pendingTarget = found;
            pendingTick = now;
            debugReason = "enter_shelter";
            return true;
        }
        retryUntil = now + RETRY_LOCK_TICKS;
        if (EcosystemSpec.Shelter.STRATEGY_REQUIRED.equals(shelter.strategy)) {
            return no("no_shelter");
        }
        if (inPlaceSafe(level, cycle)) {
            pendingInPlace = true;
            debugReason = "enter_fallback";
            return true;
        }
        return no("no_shelter_spot_unsafe");
    }

    /**
     * Diagnostics only (no behaviour depends on it): the last entry decision of {@link #canUse} ("window", "busy:target",
     * "player_or_noise", "fear", "enter_shelter", ...) or, after a wake, "woke:" plus the wake reason ("woke:noise",
     * "woke:moved", ...). Read by play-test harnesses by reflection or through this getter; also logged at DEBUG on
     * every wake.
     */
    public String debugReason() {
        return debugReason;
    }

    private boolean no(String reason) {
        debugReason = reason;
        return false;
    }

    private boolean why(String reason) {
        wakeReason = reason;
        return true;
    }

    private String busyReason() {
        if (mob.getTarget() != null) {
            return "target";
        }
        if (mob.isPassenger() || mob.isVehicle() || mob.isLeashed()) {
            return "riding_or_leash";
        }
        if (mob instanceof Animal a && a.isInLove()) {
            return "in_love";
        }
        if (speciesBusy != null && speciesBusy.test(mob)) {
            return "species";
        }
        if (mob.isOnFire() || mob.isFreezing()) {
            return "fire_or_freeze";
        }
        return "hurt";
    }

    @Override
    public boolean canContinueToUse() {
        return !ending && phase != Phase.IDLE && phase != Phase.DONE
                && mob.isAlive() && configAllows() && liveSpec() != null && liveSpec().sleepCycle != null;
    }

    @Override
    public void start() {
        ending = false;
        endedByWake = false;
        asleepApplied = false;
        visualApplied = false;
        soundState = null;
        activeCycle = null;
        ticksActive = 0;
        target = null;
        lastHealth = mob.getHealth();
        lastHurtStamp = mob.getLastHurtByMobTimestamp();
        mob.getNavigation().stop();
        mob.setJumping(false);

        if (!(mob.level() instanceof ServerLevel level)) {
            phase = Phase.DONE;
            ending = true;
            return;
        }
        long now = level.getGameTime();
        EcosystemSpec spec = liveSpec();
        EcosystemSpec.SleepCycle cycle = spec == null ? null : spec.sleepCycle;
        if (cycle == null) {
            phase = Phase.DONE;
            ending = true;
            return;
        }
        if (pendingTarget != null && now - pendingTick <= 60L) {
            target = pendingTarget;
            seekStartTick = now;
            lastRepathTick = now - REPATH_TICKS;
            phase = Phase.SEEKING;
        } else if (pendingInPlace || (!EcosystemSpec.Shelter.STRATEGY_REQUIRED.equals(cycle.shelter.strategy)
                && inPlaceSafe(level, cycle))) {
            landingStartTick = now;
            phase = Phase.LANDING;
        } else {
            retryUntil = now + RETRY_LOCK_TICKS;
            phase = Phase.DONE;
            ending = true;
        }
        pendingTarget = null;
        pendingInPlace = false;
    }

    @Override
    public void tick() {
        if (ending || phase == Phase.IDLE || phase == Phase.DONE) {
            return;
        }
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        EcosystemSpec spec = liveSpec();
        EcosystemSpec.SleepCycle cycle = spec == null ? null : spec.sleepCycle;
        if (cycle == null || !configAllows()) {
            cancel(level);
            return;
        }
        long now = level.getGameTime();
        ticksActive++;

        if (shouldWake(level, spec, cycle, now)) {
            wake(level, cycle);
            return;
        }

        switch (phase) {
            case SEEKING -> tickSeeking(level, cycle, now);
            case LANDING -> tickLanding(level, cycle, now);
            case RESTING -> tickResting(cycle);
            default -> { }
        }
    }

    @Override
    public void stop() {
        // Asleep and not ended by wake/cancel/fail (those set `ending` and finish the state eagerly): the selector
        // dropped the goal, i.e. a higher-priority goal pre-empted it (or the mob died / the config went off).
        boolean preempted = asleepApplied && !ending;
        // Opt-in (AM/Nat attach site only): a live mob whose sleep was taken over by a higher-priority goal (Nat's
        // own avoid-player / panic / follow-parent) has woken up. Never for a dead mob or a config switch-off.
        boolean preemptWake = preemptCountsAsWake && preempted && mob.isAlive() && configAllows();
        boolean woke = endedByWake || damagedSinceStart() || preemptWake;
        if (preempted) {
            debugReason = "stopped:preempted" + (woke ? "_wake" : "");
            LOGGER.debug("[BuildingBridges/Sleep] {} id={} sleep pre-empted (counts as wake: {})", idString, mob.getId(), woke);
        }
        if (!endedByWake && mob.level() instanceof ServerLevel level) {
            long now = level.getGameTime();
            if (woke && activeCycle != null) {
                // preempted by panic or similar because of a hit: still a wake for lock and sound purposes
                wakeLockUntil = now + activeCycle.wakeLockTicks;
            } else if (preempted) {
                wakeLockUntil = Math.max(wakeLockUntil, now + PREEMPT_LOCK_TICKS); // no flapping around Tempt / FollowParent
            }
        }
        finishSleepState(woke);
        CacSleepSync.set(mob, false); // always, whatever the path that got us here
        SleepFacingLock.release(mob); // always as well (unload / dimension change: SleepFacingLock drops removed mobs)
        PathNavigation nav = mob.getNavigation();
        nav.stop();
        phase = Phase.IDLE;
        ending = false;
        endedByWake = false;
        target = null;
        pendingTarget = null;
        pendingInPlace = false;
        activeCycle = null;
    }

    // ------------------------------------------------------------------ //
    //  Phases                                                              //
    // ------------------------------------------------------------------ //

    private void tickSeeking(ServerLevel level, EcosystemSpec.SleepCycle cycle, long now) {
        BlockPos t = target;
        if (t == null) {
            onSeekFailed(level, cycle, now);
            return;
        }
        Vec3 c = Vec3.atBottomCenterOf(t);
        double dx = c.x - mob.getX();
        double dz = c.z - mob.getZ();
        double dy = c.y - mob.getY();
        if (dx * dx + dz * dz <= ARRIVE_HORIZONTAL_SQR && Math.abs(dy) <= ARRIVE_VERTICAL) {
            mob.getNavigation().stop();
            phase = Phase.LANDING;
            landingStartTick = now;
            holdStill();
            return;
        }
        if (now - seekStartTick > cycle.shelter.timeoutTicks) {
            onSeekFailed(level, cycle, now);
            return;
        }
        PathNavigation nav = mob.getNavigation();
        if (nav.isDone() && now - lastRepathTick >= REPATH_TICKS) {
            lastRepathTick = now;
            Path path = nav.createPath(t, 0);
            if (path == null || !path.canReach() || !nav.moveTo(path, SEEK_SPEED)) {
                onSeekFailed(level, cycle, now);
            }
        }
    }

    private void onSeekFailed(ServerLevel level, EcosystemSpec.SleepCycle cycle, long now) {
        mob.getNavigation().stop();
        target = null;
        if (EcosystemSpec.Shelter.STRATEGY_SEEK_THEN_FALLBACK.equals(cycle.shelter.strategy) && inPlaceSafe(level, cycle)) {
            phase = Phase.LANDING;
            landingStartTick = now;
        } else {
            fail(now);
        }
    }

    private void tickLanding(ServerLevel level, EcosystemSpec.SleepCycle cycle, long now) {
        holdStill();
        if (grounded(cycle)) {
            beginRest(level, cycle, now);
        } else if (now - landingStartTick > LANDING_TIMEOUT_TICKS) {
            fail(now);
        }
    }

    private void beginRest(ServerLevel level, EcosystemSpec.SleepCycle cycle, long now) {
        if (restSpotUnsafe(level)) {
            fail(now);
            return;
        }
        restPos = mob.position();
        restInWater = waterContext(cycle.shelter); // drift limit follows the medium the mob actually rests in
        restHadCover = !level.canSeeSky(mob.blockPosition());
        restDeadline = now + restDuration(level, cycle);
        mob.getNavigation().stop();
        mob.setJumping(false);
        // Same call the unregistered CAC red panda SleepGoal.start uses: clears a lingering MOVE_TO op.
        // Skipped for flying move controls and for floaters (setting MOVE_TO would re-enable no-gravity flight)
        // and for mobs resting in water. Only when a MOVE_TO is actually pending (hasWanted): MoveControl.tick turns
        // MOVE_TO into WAIT every tick, so normally none is, and a fresh MOVE_TO toward the mob's own feet is what
        // hopping mobs read as "hop now" (AM kangaroo customServerAiStep: onGround && moveControl.hasWanted() ->
        // startJumping, the same tick, after the goals: bug K1, the goal then woke on the hop apex).
        if (mob.onGround() && !mob.isInWater() && !mob.isNoGravity() && !(mob.getMoveControl() instanceof FlyingMoveControl)
                && mob.getMoveControl().hasWanted()) {
            mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), 0.0D);
        }
        activeCycle = cycle;
        if (!EcosystemSpec.SleepCycle.VISUAL_NONE.equals(cycle.visual)) {
            EcosystemSleepVisualSupport.set(mob, true);
            visualApplied = true;
        }
        CacSleepSync.set(mob, true);
        asleepApplied = true;
        // keep the facing it fell asleep with (refreshed every resting tick, released in finishSleepState / stop)
        SleepFacingLock.hold(mob, CacSleepSync::isAsleep);
        soundState = SleepSoundPlayer.start(mob, cycle);
        phase = Phase.RESTING;
        ticksActive = 0;
    }

    private void tickResting(EcosystemSpec.SleepCycle cycle) {
        holdStill();
        SleepFacingLock.hold(mob, CacSleepSync::isAsleep); // refresh; the yaw was captured in beginRest
        SleepSoundPlayer.tick(mob, cycle, soundState);
    }

    /** Keep the mob still: no navigation, no input, no jump; the dragonfly (no gravity) is pulled down. */
    private void holdStill() {
        mob.getNavigation().stop();
        mob.setSpeed(0.0F);
        mob.setXxa(0.0F);
        mob.setYya(0.0F);
        mob.setZza(0.0F);
        mob.setJumping(false);
        if (mob.isNoGravity() && !mob.isInWater()) {
            // The dragonfly never lands by itself (MoveControl sets noGravity and its travel has no gravity):
            // replicate the native sit pull. Ladybug / shima enaga get gravity back from FlyingMoveControl
            // when idle (UNVERIFIED-F), so they never reach this branch.
            Vec3 dm = mob.getDeltaMovement();
            mob.setDeltaMovement(0.0D, Math.max(dm.y - DESCENT_PULL, -MAX_DESCENT), 0.0D);
        }
    }

    // ------------------------------------------------------------------ //
    //  Ending                                                              //
    // ------------------------------------------------------------------ //

    /** Wake condition: lock re-entry, switch everything off now, let the selector stop the goal. */
    private void wake(ServerLevel level, EcosystemSpec.SleepCycle cycle) {
        debugReason = "woke:" + wakeReason;
        LOGGER.debug("[BuildingBridges/Sleep] {} id={} woke ({}) phase={} at {}", idString, mob.getId(), wakeReason, phase,
                mob.blockPosition());
        if (asleepApplied) {
            // only a mob that actually slept is locked out; a wake while still seeking / landing is not
            wakeLockUntil = level.getGameTime() + cycle.wakeLockTicks;
        }
        endedByWake = true;
        ending = true;
        finishSleepState(true);
    }

    /** Not a wake: config disabled or profile gone while running. */
    private void cancel(ServerLevel level) {
        debugReason = "cancelled";
        endedByWake = false;
        ending = true;
        retryUntil = level.getGameTime() + RETRY_LOCK_TICKS;
        finishSleepState(false);
    }

    /** Could not reach a restable state (no shelter, landing failed, unsafe spot). */
    private void fail(long now) {
        debugReason = "failed:" + phase;
        endedByWake = false;
        ending = true;
        retryUntil = now + RETRY_LOCK_TICKS;
        phase = Phase.DONE;
        finishSleepState(false);
    }

    /** Idempotent: visual, client sync and sounds off together. */
    private void finishSleepState(boolean woke) {
        // before the early return: every wake / cancel / fail / stop path frees the facing in this very tick, so the
        // level-END lock pass never holds a mob that is turning to flee
        SleepFacingLock.release(mob);
        if (!asleepApplied) {
            return;
        }
        asleepApplied = false;
        if (visualApplied) {
            visualApplied = false;
            EcosystemSleepVisualSupport.set(mob, false);
        }
        CacSleepSync.set(mob, false);
        if (activeCycle != null) {
            SleepSoundPlayer.stop(mob, activeCycle, soundState, woke);
        }
        soundState = null;
    }

    private boolean damagedSinceStart() {
        return mob.hurtTime > 0
                || mob.getLastHurtByMobTimestamp() != lastHurtStamp
                || mob.getHealth() < lastHealth - 1.0E-4F;
    }

    // ------------------------------------------------------------------ //
    //  Wake checks                                                         //
    // ------------------------------------------------------------------ //

    private boolean shouldWake(ServerLevel level, EcosystemSpec spec, EcosystemSpec.SleepCycle cycle, long now) {
        EcosystemSpec.Shelter shelter = cycle.shelter;
        boolean resting = phase == Phase.RESTING;

        // --- every tick, cheap ---
        if (tameBlocked()) {
            return why("tame");
        }
        if (isBusyStructural()) {
            return why("busy:" + busyReason());
        }
        if (damagedSinceStart()) {
            return why("damage");
        }
        lastHealth = Math.max(lastHealth, mob.getHealth()); // regeneration must not mask a later hit
        if (mob.getTarget() != null && cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_COMBAT_TARGET)) {
            return why("combat_target");
        }
        if (mob.isOnFire() || mob.isFreezing()) {
            return why("fire_or_freeze");
        }
        if (shelter.isWaterOnly()) {
            if (!mob.isInWater()) {
                return why("lost_water"); // lost water
            }
        } else {
            if (shelter.isLandOnly() && mob.isInWater()) {
                return why("in_water"); // a land sleeper that ends up in water; 'either' does not wake merely for water
            }
            // Out of air only counts while actually submerged: a mob that just left water refills its air supply.
            if (mob.isUnderWater() && mob.getAirSupply() < mob.getMaxAirSupply()) {
                return why("air");
            }
        }
        long clock = sleepClock(level, cycle);
        if (clock < 0L || !cycle.inWindow(clock)) {
            return why("schedule_end"); // schedule_end (always active)
        }
        if (resting) {
            if (now >= restDeadline) {
                return why("rest_deadline");
            }
            if (restInWater) {
                if (mob.position().distanceToSqr(restPos) > MOVED_WATER_SQR) {
                    return why("moved_water"); // drifted from the rest point (3D, unchanged)
                }
            } else {
                // Land: horizontal displacement only (a push still wakes), plus separate vertical limits, so an
                // in-place hop (kangaroo apex +1.709) is not "moved". A drop keeps the old 1.5 limit.
                double dx = mob.getX() - restPos.x;
                double dz = mob.getZ() - restPos.z;
                double rise = mob.getY() - restPos.y;
                if (dx * dx + dz * dz > MOVED_LAND_SQR) {
                    return why("moved_horizontal");
                }
                if (rise < -MOVED_LAND_DROP) {
                    return why("moved_drop");
                }
                if (rise > MOVED_LAND_RISE) {
                    return why("moved_rise");
                }
            }
        }

        // --- cadences (staggered by entity id) ---
        int phaseTick = ticksActive + mob.getId();
        if (phaseTick % 10 == 0 && playerNoiseDisturbance(level, spec, cycle)) {
            return why(lastDisturber); // "player", "noise:<id>"
        }
        if (phaseTick % 20 == 5 && fearDisturbance(level, spec, cycle)) {
            return why(lastDisturber); // "fear:<id>"
        }
        if (resting && phaseTick % 40 == 15) {
            BlockPos feet = mob.blockPosition();
            if (weatherWakes(level, cycle, feet)) {
                return why("weather");
            }
            if (restSpotUnsafe(level)) {
                return why("spot_unsafe"); // shelter validity: spot broken
            }
            if (restHadCover && level.canSeeSky(feet)) {
                return why("cover_lost");
            }
        }
        return false;
    }

    /** Reasons that hold regardless of the profile trigger list. */
    private boolean isBusyStructural() {
        if (mob.isPassenger() || mob.isVehicle() || mob.isLeashed()) {
            return true;
        }
        if (mob instanceof Animal a && a.isInLove()) {
            return true;
        }
        return speciesBusy != null && speciesBusy.test(mob);
    }

    /** Entry gate "not busy". */
    private boolean isBusy() {
        if (mob.getTarget() != null || isBusyStructural()) {
            return true;
        }
        if (mob.hurtTime > 0
                || (mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < RECENT_HURT_TICKS)) {
            return true;
        }
        return mob.isOnFire() || mob.isFreezing();
    }

    private boolean weatherWakes(ServerLevel level, EcosystemSpec.SleepCycle cycle, BlockPos pos) {
        // UNVERIFIED-F: isRainingAt already requires sky exposure, so a covered sleeper is not woken by rain.
        if (cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_RAIN_EXPOSURE) && level.isRainingAt(pos)) {
            return true;
        }
        return cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_THUNDER)
                && level.isThundering() && level.canSeeSky(pos);
    }

    /** Players (proximity, noise) and noisy mobs (noise) near the mob. One combined query. */
    private boolean playerNoiseDisturbance(ServerLevel level, EcosystemSpec spec, EcosystemSpec.SleepCycle cycle) {
        boolean wantPlayer = cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_PLAYER_PROXIMITY);
        boolean wantNoise = cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_NOISE);
        if (!wantPlayer && !wantNoise) {
            return false;
        }
        double playerR = wantPlayer ? cycle.playerWakeRadius : 0.0D;
        double noiseR = wantNoise ? cycle.noiseWakeRadius : 0.0D;
        double reach = Math.max(playerR, noiseR);
        if (reach <= 0.0D) {
            return false;
        }
        double threshold = cycle.noiseMotionThreshold;
        AABB box = mob.getBoundingBox().inflate(reach);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != mob && e.isAlive() && !e.isSpectator());
        for (LivingEntity e : near) {
            double dist = mob.distanceTo(e);
            if (e instanceof Player p) {
                if (p.isCreative()) {
                    continue;
                }
                boolean sneaking = p.isShiftKeyDown();
                // sneaking suppresses ordinary proximity and noise, never contact
                if (wantPlayer && dist <= playerR && (!sneaking || dist <= CONTACT_RADIUS)) {
                    lastDisturber = "player";
                    return true;
                }
                if (wantNoise && !sneaking && dist <= noiseR && horizontalSpeed(p) > threshold) {
                    lastDisturber = "noise:player";
                    return true;
                }
            } else if (wantNoise && e instanceof Mob && dist <= noiseR) {
                EntityType<?> type = e.getType();
                if (type == mob.getType() || spec.isNeutral(type) || spec.isSymbiote(type)
                        || CacSleepSync.isAsleep(e)) {
                    continue;
                }
                if (horizontalSpeed(e) > threshold) {
                    lastDisturber = "noise:" + ForgeRegistries.ENTITY_TYPES.getKey(type);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean fearDisturbance(ServerLevel level, EcosystemSpec spec, EcosystemSpec.SleepCycle cycle) {
        if (!cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_FEARED_ENTITY) || spec.fears.isEmpty()) {
            return false;
        }
        double r = cycle.fearWakeRadius;
        if (r <= 0.0D) {
            return false;
        }
        AABB box = mob.getBoundingBox().inflate(r);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, box, e -> isFeared(spec, e));
        for (LivingEntity e : near) {
            if (mob.distanceTo(e) <= r) {
                lastDisturber = "fear:" + ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
                return true;
            }
        }
        return false;
    }

    private boolean isFeared(EcosystemSpec spec, LivingEntity e) {
        if (e == mob || !e.isAlive() || e.isSpectator() || !spec.isFear(e.getType())) {
            return false;
        }
        if (e instanceof Player p && p.isCreative()) {
            return false;
        }
        if (EcosystemTameGuard.isProtectedPet(e)) {
            return false;
        }
        // same age asymmetry as EcosystemFearAvoidGoal: a juvenile-prey baby is not a fear
        return !(e.isBaby() && spec.isJuvenilePrey(e.getType()));
    }

    /** Horizontal movement per tick from the position delta and the delta movement, whichever is larger. */
    private static double horizontalSpeed(LivingEntity e) {
        double dx = e.getX() - e.xo;
        double dz = e.getZ() - e.zo;
        double moved = Math.sqrt(dx * dx + dz * dz);
        Vec3 dm = e.getDeltaMovement();
        double vel = Math.sqrt(dm.x * dm.x + dm.z * dm.z);
        return Math.max(moved, vel);
    }

    // ------------------------------------------------------------------ //
    //  Time helpers                                                        //
    // ------------------------------------------------------------------ //

    /**
     * The clock the rest windows are matched against: {@code getDayTime()} in a dimension with a day cycle (always,
     * so CAC is unchanged); in a fixed-time dimension {@code getGameTime()} when the profile sets
     * {@code use_game_time_when_fixed}, else -1 (= never sleep there). Callers reduce it modulo 24000.
     */
    private static long sleepClock(ServerLevel level, EcosystemSpec.SleepCycle cycle) {
        if (!level.dimensionType().hasFixedTime()) {
            return level.getDayTime();
        }
        return cycle.useGameTimeWhenFixed ? level.getGameTime() : -1L;
    }

    /** {elapsed since the window start, remaining until the window end} of the window containing the time, or null. */
    @Nullable
    private static long[] windowTimes(EcosystemSpec.SleepCycle cycle, long dayTime) {
        long t = Math.floorMod(dayTime, 24000L);
        for (EcosystemSpec.RestWindow w : cycle.restWindows) {
            if (w.contains(t)) {
                return new long[] {Math.floorMod(t - w.start, 24000L), Math.floorMod(w.end - t, 24000L)};
            }
        }
        return null;
    }

    private long entryJitter(EcosystemSpec.SleepCycle cycle) {
        if (cycle.entryJitterTicks <= 0) {
            return 0L;
        }
        return Math.floorMod(mob.getUUID().hashCode(), cycle.entryJitterTicks);
    }

    /** Deterministic per mob and per day, inside [min_rest_ticks, max_rest_ticks]. */
    private long restDuration(ServerLevel level, EcosystemSpec.SleepCycle cycle) {
        int min = cycle.minRestTicks;
        int max = Math.max(min, cycle.maxRestTicks);
        long clock = sleepClock(level, cycle);
        long h = mob.getUUID().getLeastSignificantBits() ^ ((clock < 0L ? level.getDayTime() : clock) / 24000L) * 0x9E3779B97F4A7C15L;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return min + Math.floorMod(h, (long) (max - min + 1));
    }

    // ------------------------------------------------------------------ //
    //  Spot and shelter evaluation                                         //
    // ------------------------------------------------------------------ //

    private boolean isFlyer() {
        return mob.isNoGravity()
                || mob.getMoveControl() instanceof FlyingMoveControl
                || mob.getNavigation() instanceof FlyingPathNavigation;
    }

    private boolean grounded(EcosystemSpec.SleepCycle cycle) {
        EcosystemSpec.Shelter shelter = cycle.shelter;
        if (shelter.isWaterOnly()) {
            return mob.isInWater();
        }
        return shelter.isEither() ? (mob.isInWater() || mob.onGround()) : mob.onGround();
    }

    /** True when shelter cells and the rest itself are judged as water: water-only mobs, and 'either' mobs now in water. */
    private boolean waterContext(EcosystemSpec.Shelter shelter) {
        return shelter.isWaterOnly() || (shelter.isEither() && mob.isInWater());
    }

    private static boolean hazard(BlockState s) {
        return s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.CACTUS)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE)
                || s.getFluidState().is(FluidTags.LAVA);
    }

    /**
     * The mob stands on or in a hazard, or on a chest. CAC's ChestBlockMixin counts any sitting-pose CAC
     * tamable standing on a chest as "a cat sits on it" (the chest cannot be opened), so a sleeper must
     * never rest on a {@link ChestBlock}.
     */
    private boolean restSpotUnsafe(ServerLevel level) {
        BlockPos feet = mob.blockPosition();
        BlockState atFeet = level.getBlockState(feet);
        BlockState onPos = level.getBlockState(mob.getOnPos());
        BlockState below = level.getBlockState(feet.below());
        return atFeet.getBlock() instanceof ChestBlock || onPos.getBlock() instanceof ChestBlock
                || below.getBlock() instanceof ChestBlock
                || hazard(atFeet) || hazard(onPos) || hazard(below);
    }

    /** True when resting at the current position is acceptable (no search, fallback or in_place). */
    private boolean inPlaceSafe(ServerLevel level, EcosystemSpec.SleepCycle cycle) {
        EcosystemSpec.Shelter shelter = cycle.shelter;
        BlockPos feet = mob.blockPosition();
        if (restSpotUnsafe(level) || weatherWakes(level, cycle, feet)) {
            return false;
        }
        if (shelter.isWaterOnly()) {
            return mob.isInWater();
        }
        if (mob.isInWater()) {
            return shelter.isEither() && !mob.isUnderWater(); // floating in place; land-only mobs never rest in water
        }
        return mob.onGround() || (isFlyer() && landingSupport(level, feet));
    }

    /** Within 8 blocks below there is a dry, sturdy, non-chest, non-hazard support (a flyer can land there). */
    private boolean landingSupport(ServerLevel level, BlockPos feet) {
        for (int i = 1; i <= 8; i++) {
            BlockPos p = feet.below(i);
            BlockState st = level.getBlockState(p);
            if (!st.getFluidState().isEmpty()) {
                return false;
            }
            if (!st.getCollisionShape(level, p).isEmpty()) {
                return !(st.getBlock() instanceof ChestBlock) && !hazard(st) && st.isFaceSturdy(level, p, Direction.UP);
            }
        }
        return false;
    }

    private List<Danger> gatherDangers(ServerLevel level, EcosystemSpec spec, EcosystemSpec.SleepCycle cycle) {
        double radius = Math.max(cycle.fearWakeRadius, cycle.playerWakeRadius);
        boolean wantFear = cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_FEARED_ENTITY) && !spec.fears.isEmpty();
        boolean wantPlayer = cycle.hasTrigger(EcosystemSpec.SleepCycle.TRIGGER_PLAYER_PROXIMITY);
        List<Danger> out = new ArrayList<>();
        if ((!wantFear && !wantPlayer) || radius <= 0.0D) {
            return out;
        }
        AABB box = mob.getBoundingBox().inflate(cycle.shelter.radius + radius);
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != mob && e.isAlive() && !e.isSpectator());
        for (LivingEntity e : near) {
            if (wantFear && isFeared(spec, e)) {
                out.add(new Danger(e.getX(), e.getY(), e.getZ(), cycle.fearWakeRadius));
            } else if (wantPlayer && e instanceof Player p && !p.isCreative() && !p.isShiftKeyDown()) {
                out.add(new Danger(p.getX(), p.getY(), p.getZ(), cycle.playerWakeRadius));
            }
        }
        return out;
    }

    /**
     * Samples at most {@link #SAMPLE_COLUMNS} random columns (plus the current cell) inside the shelter
     * radius, evaluates cells with cheap fail-fast tests, then confirms reachability for the best two by
     * pathfinding. Never scans a cube. Returns the chosen feet cell or null.
     */
    @Nullable
    private BlockPos findShelter(ServerLevel level, EcosystemSpec spec, EcosystemSpec.SleepCycle cycle) {
        EcosystemSpec.Shelter shelter = cycle.shelter;
        List<Danger> dangers = gatherDangers(level, spec, cycle);
        boolean water = waterContext(shelter);
        BlockPos origin = mob.blockPosition();
        RandomSource rnd = mob.getRandom();
        List<Candidate> found = new ArrayList<>(SAMPLE_COLUMNS + 1);

        double own = evaluate(level, cycle, origin, dangers, water);
        if (!Double.isNaN(own)) {
            found.add(new Candidate(origin, own));
        }
        int r = Math.max(1, shelter.radius);
        int vr = Math.max(0, shelter.verticalRadius);
        int span = 2 * vr + 1;
        for (int i = 0; i < SAMPLE_COLUMNS; i++) {
            int dx = rnd.nextInt(2 * r + 1) - r;
            int dz = rnd.nextInt(2 * r + 1) - r;
            int startDy = rnd.nextInt(span);
            for (int k = 0; k < span; k++) {
                int dy = ((startDy + k) % span) - vr;
                BlockPos pos = origin.offset(dx, dy, dz);
                double score = evaluate(level, cycle, pos, dangers, water);
                if (!Double.isNaN(score)) {
                    found.add(new Candidate(pos, score));
                    break; // first valid cell of this column
                }
            }
        }
        if (found.isEmpty()) {
            return null;
        }
        found.sort(Comparator.comparingDouble(Candidate::score));
        PathNavigation nav = mob.getNavigation();
        int tries = 0;
        for (Candidate c : found) {
            if (c.pos().equals(origin) || mob.distanceToSqr(Vec3.atBottomCenterOf(c.pos())) < 4.0D) {
                return c.pos(); // already there, no path needed
            }
            if (tries++ >= SHELTER_PATH_TRIES) {
                break;
            }
            Path path = nav.createPath(c.pos(), 0);
            if (path != null && path.canReach()) {
                return c.pos();
            }
        }
        return null;
    }

    /** Score (lower is better) of a feet cell as a rest spot, or NaN when it is not valid. */
    private double evaluate(ServerLevel level, EcosystemSpec.SleepCycle cycle, BlockPos feet, List<Danger> dangers,
                            boolean water) {
        EcosystemSpec.Shelter shelter = cycle.shelter;
        if (!level.hasChunkAt(feet) || !level.getWorldBorder().isWithinBounds(feet)) {
            return Double.NaN;
        }
        BlockState atFeet = level.getBlockState(feet);
        FluidState fluid = atFeet.getFluidState();
        BlockPos belowPos = feet.below();
        BlockState below = level.getBlockState(belowPos);

        if (water) {
            if (!fluid.is(FluidTags.WATER)) {
                return Double.NaN;
            }
            if (shelter.isEither() && level.getFluidState(feet.above()).is(FluidTags.WATER)) {
                return Double.NaN; // an 'either' mob floats at the surface, it does not rest submerged
            }
        } else {
            if (!fluid.isEmpty()) {
                return Double.NaN;
            }
            VoxelShape shape = atFeet.getCollisionShape(level, feet);
            if (!shape.isEmpty() && shape.max(Direction.Axis.Y) > 0.125D) {
                return Double.NaN; // not room to stand (carpets and snow layers are fine)
            }
            if (shelter.requireGround && !below.isFaceSturdy(level, belowPos, Direction.UP)) {
                return Double.NaN;
            }
        }
        if (hazard(atFeet) || hazard(below) || hazard(level.getBlockState(feet.above()))
                || atFeet.getBlock() instanceof ChestBlock || below.getBlock() instanceof ChestBlock) {
            return Double.NaN;
        }
        if (shelter.isWaterOnly() && !below.isFaceSturdy(level, belowPos, Direction.UP) && shelter.hasNoBlockPreference()) {
            return Double.NaN; // aquatic: needs a reachable floor (a plant match is checked below)
        }
        if (!shelter.hasNoBlockPreference() && !matchesPreference(level, shelter, feet, atFeet, below)) {
            return Double.NaN;
        }
        boolean sky = level.canSeeSky(feet);
        if (shelter.requireCover && sky) {
            return Double.NaN;
        }
        int skyLight = level.getBrightness(LightLayer.SKY, feet);
        if (shelter.maxSkyLight < 15 && skyLight > shelter.maxSkyLight) {
            return Double.NaN;
        }
        double cx = feet.getX() + 0.5D;
        double cy = feet.getY();
        double cz = feet.getZ() + 0.5D;
        double nearestDanger = 16.0D;
        for (Danger d : dangers) {
            double dist = Math.sqrt((cx - d.x()) * (cx - d.x()) + (cy - d.y()) * (cy - d.y()) + (cz - d.z()) * (cz - d.z()));
            if (dist < d.radius()) {
                return Double.NaN;
            }
            nearestDanger = Math.min(nearestDanger, dist);
        }
        double distance = Math.sqrt(mob.distanceToSqr(cx, cy, cz));
        return distance + (sky ? 3.0D : 0.0D) + skyLight * 0.2D - nearestDanger * 0.25D;
    }

    /** The feet cell, the cell below or a horizontal neighbour is one of the preferred shelter blocks. */
    private static boolean matchesPreference(ServerLevel level, EcosystemSpec.Shelter shelter, BlockPos feet,
                                             BlockState atFeet, BlockState below) {
        if (shelter.matches(atFeet) || shelter.matches(below)) {
            return true;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (shelter.matches(level.getBlockState(feet.relative(d)))) {
                return true;
            }
        }
        return false;
    }
}
