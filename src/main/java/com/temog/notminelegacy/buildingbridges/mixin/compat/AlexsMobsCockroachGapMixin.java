package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.github.alexthe666.alexsmobs.entity.EntityCentipedeHead;
import com.github.alexthe666.alexsmobs.entity.EntityCockroach;
import com.github.alexthe666.alexsmobs.entity.ai.AnimalAIFleeLight;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBedHide;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBreedingState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBurrowState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerCampState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerReserve;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerFoodHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachDarknessGuiderGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachFlightWanderGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachGapNavigation;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMoveMode;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachMovementState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachShelterActivityState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.LightShelterCache;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachPheromoneHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSwarmPressure;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachThreats;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachWallClimbGoal;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.Container;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCockroach")
public abstract class AlexsMobsCockroachGapMixin extends Animal
        implements CockroachBurrowState, CockroachHeldState, CockroachContainerCampState,
        CockroachShelterActivityState, CockroachBreedingState {
    private static final EntityDimensions BUILDINGBRIDGES_COCKROACH_CRAWL_SIZE =
            EntityDimensions.scalable(0.4F, 0.3F);
    private static final EntityDimensions BUILDINGBRIDGES_COCKROACH_DANCE_SIZE =
            EntityDimensions.scalable(0.7F, 0.9F);

    protected AlexsMobsCockroachGapMixin(EntityType<? extends Animal> entityType, Level level) {
        super(entityType, level);
    }

    @Shadow(remap = false)
    public abstract boolean isDancing();

    @Shadow(remap = false)
    public int timeUntilNextEgg;

    @Unique
    private static final int BUILDINGBRIDGES_EGG_TIMER_BASE = 24000;

    @Unique
    private static final int BUILDINGBRIDGES_EGG_READY_HOLD_TICKS = 120;

    @Unique
    private static final int BUILDINGBRIDGES_CHEST_OOTHECA_EXIT_DELAY = 20;

    @Unique
    private static final double BUILDINGBRIDGES_CONTAINER_GROWN_EXIT_CHANCE = 0.4D;

    @Unique
    private static final Map<String, Long> BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS = new HashMap<>();

    @Unique
    private static final Map<String, Integer> BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS = new HashMap<>();

    @Unique
    private static final Map<String, LightShelterCache> BUILDINGBRIDGES_LIGHT_SHELTER_CACHE = new HashMap<>();

    @Unique
    private static final double BUILDINGBRIDGES_GAP_ASSIST_ACCELERATION = 0.025D;

    @Unique
    private static final double BUILDINGBRIDGES_GAP_ASSIST_MAX_SPEED = 0.08D;

    @Unique
    private static final double BUILDINGBRIDGES_BURROW_ASSIST_ACCELERATION = 0.002D;

    @Unique
    private static final double BUILDINGBRIDGES_BURROW_ASSIST_MAX_SPEED = 0.012D;

    @Unique
    private static final int BUILDINGBRIDGES_MAX_BURROW_TICKS = 35;

    @Unique
    private static final int BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS = 60;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SCARE_THRESHOLD = 7;

    @Unique
    private static final int BUILDINGBRIDGES_DARK_SHELTER_THRESHOLD = 7;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL = 40;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_REPATH_INTERVAL = 10;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_RADIUS = 6;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_VERTICAL_RADIUS = 2;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_TICKS = 60;

    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_CELL_SHIFT = 3;

    /** Fix 3a: replaces the old flat 1.65D pursuit speed. Applied when {@code
     *  buildingbridges$lightShelterTarget} is a container — closing on a container from range was
     *  the "race to it far too fast" complaint. */
    @Unique
    private static final double BUILDINGBRIDGES_CONTAINER_APPROACH_SPEED = 1.0D;
    /** Fix 3a: applied when the light-shelter target is a plain dark block instead of a container. */
    @Unique
    private static final double BUILDINGBRIDGES_DARK_SHELTER_APPROACH_SPEED = 1.15D;
    /** Fix 3a: {@code seekEmergencyContainerShelter} only — a genuine emergency (spider grab, on
     *  fire, recent attacker, pheromones), not routine light-avoidance, so it keeps the fastest
     *  approach of the three. */
    @Unique
    private static final double BUILDINGBRIDGES_EMERGENCY_SHELTER_SPEED = 1.3D;

    /** #4c: a held {@code buildingbridges$lightShelterTarget} (either method below — they share the
     *  field) that hasn't closed this many blocks within {@link
     *  #BUILDINGBRIDGES_LIGHT_SHELTER_STALL_TICKS} — e.g. reachable at search time and no longer is
     *  — is dropped instead of parked against forever, mirroring the ootheca A6 stall check. */
    @Unique
    private static final double BUILDINGBRIDGES_LIGHT_SHELTER_STALL_DISTANCE = 0.5D;
    @Unique
    private static final int BUILDINGBRIDGES_LIGHT_SHELTER_STALL_TICKS = 100;

    @Unique
    private static final int BUILDINGBRIDGES_OOTHECA_SEARCH_INTERVAL = 40;
    /** Longer cooldown after a FAILED ootheca-site search — avoids re-running the heavy nested
     *  block/water scan every 40 ticks for an egg-ready cockroach in a base with no valid site. */
    private static final int BUILDINGBRIDGES_OOTHECA_FAIL_INTERVAL = 200;
    /** A6: at most this many ranked candidates from {@link #buildingbridges$findSafeOothecaSiteCandidates}
     *  get an actual {@code createPath} reachability probe per search — a scored-best site that a
     *  roach cannot actually path to is worthless, but probing every candidate in the search box
     *  would be far too expensive. */
    @Unique
    private static final int BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT = 4;
    /** A6: an ootheca target the roach has made no progress toward (never gotten closer) for this
     *  many ticks is dropped and the FAIL cooldown applies, rather than parking against it forever
     *  (e.g. a "reachable at search time" site that a player has since walled off). */
    @Unique
    private static final int BUILDINGBRIDGES_OOTHECA_STALL_TICKS = 100;

    @Unique
    private static final int BUILDINGBRIDGES_PASSAGE_SEARCH_INTERVAL = 5;
    /** How long a computed ootheca-site verdict (current position safe? target still valid?) is
     *  trusted before re-running isSafeOothecaSite. That check ends in the radius^3 water scan,
     *  and it used to run twice per tick for every egg-ready cockroach for the whole 120-tick
     *  hold. Sites do not change tick-to-tick; a 1s re-verify is behaviour-invisible. */
    @Unique
    private static final int BUILDINGBRIDGES_OOTHECA_SITE_RECHECK_TICKS = 20;
    /** How long the emergency-shelter verdict (target/fire/light/pheromone + 8-block spider AABB
     *  query) is trusted. It was recomputed up to three times per tick per cockroach. */
    @Unique
    private static final int BUILDINGBRIDGES_EMERGENCY_SHELTER_CACHE_TICKS = 5;

    @Unique
    private static final int BUILDINGBRIDGES_EXILED_TOUCHED_ENTRY_INTERVAL = 20;

    @Unique
    private static final int BUILDINGBRIDGES_EXILED_NEARBY_ENTRY_INTERVAL = 100;

    @Unique
    private static final int BUILDINGBRIDGES_SWARM_CUSTOM_TICK_INTERVAL = 100;

    @Unique
    private static final int BUILDINGBRIDGES_SWARM_REPATH_INTERVAL = 40;

    @Unique
    private static final int BUILDINGBRIDGES_CONTAINER_ENTRY_WINDOW_TICKS = 10;

    @Unique
    private static final int BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS_PER_WINDOW = 3;

    @Unique
    private boolean buildingbridges$wasNoPhysics;

    @Unique
    private BlockPos buildingbridges$oothecaTarget;

    @Unique
    private boolean buildingbridges$queuedChestOotheca;

    @Unique
    private int buildingbridges$chestOothecaExitDelay;

    @Unique
    private BlockPos buildingbridges$burrowBlock;

    @Unique
    private Direction buildingbridges$burrowExitFace;

    @Unique
    private int buildingbridges$burrowTicks;

    @Unique
    private double buildingbridges$burrowY;

    @Unique
    private BlockPos buildingbridges$containerCampBlock;

    @Unique
    private int buildingbridges$containerCampTicks;

    @Unique
    private int buildingbridges$containerFoodSlot = -1;

    @Unique
    private int buildingbridges$containerNoFoodTicks;

    @Unique
    private int buildingbridges$containerMaintenanceTicks;

    @Unique
    private double buildingbridges$containerCampY;

    @Unique
    private Direction buildingbridges$containerEntryFace;

    @Unique
    private boolean buildingbridges$containerCampWasInvisible;

    @Unique
    private boolean buildingbridges$containerCampWasNoAi;

    @Unique
    private boolean buildingbridges$containerCampWasNoPhysics;

    @Unique
    private boolean buildingbridges$containerCampEmergencyShelter;

    @Unique
    private int buildingbridges$climbSuppressTicks;

    @Unique
    private LivingEntity buildingbridges$heldBySpider;

    @Unique
    private BlockPos buildingbridges$lightShelterTarget;

    @Unique
    private int buildingbridges$lightShelterSearchCooldown;

    /** #4c progress tracking for the currently-held {@link #buildingbridges$lightShelterTarget} —
     *  mirrors the ootheca A6 progress fields further down. A target that differs from {@code
     *  lightShelterProgressTarget} means "start tracking fresh", not "stalled". */
    @Unique
    private BlockPos buildingbridges$lightShelterProgressTarget;
    @Unique
    private double buildingbridges$lightShelterBestDistance;
    @Unique
    private int buildingbridges$lightShelterProgressTick;

    @Unique
    private int buildingbridges$oothecaSearchCooldown;

    @Unique
    private int buildingbridges$passageSearchCooldown;

    @Unique
    private int buildingbridges$pressureCacheTick = Integer.MIN_VALUE;

    @Unique
    private boolean buildingbridges$pressureCachedExiled;

    @Unique
    private boolean buildingbridges$pressureCachedSwarming;

    @Unique
    private int buildingbridges$lastCustomMemoryClearTick = Integer.MIN_VALUE;
    @Unique
    private int buildingbridges$emergencyShelterCacheTick = Integer.MIN_VALUE;
    @Unique
    private boolean buildingbridges$emergencyShelterCached;
    @Unique
    private BlockPos buildingbridges$oothecaCheckedPos;
    @Unique
    private boolean buildingbridges$oothecaCheckedPosSafe;
    @Unique
    private int buildingbridges$oothecaCheckedPosTick = Integer.MIN_VALUE;
    @Unique
    private int buildingbridges$oothecaTargetValidTick = Integer.MIN_VALUE;
    /** 1d/A5: set by the {@code spawnAtLocation} wrap when AM's own tick tried to drop an egg but
     *  no canonical site was available at this exact position (the HEAD pre-gate below should
     *  normally prevent reaching that point at all — this is the backstop). Consumed and cleared by
     *  {@link #buildingbridges$rearmDeferredEggTimer} at RETURN, same tick. */
    @Unique
    private boolean buildingbridges$eggDeferred;
    /** A6 progress tracking for the current {@link #buildingbridges$oothecaTarget} — the target
     *  these three fields describe progress for; a different {@code oothecaTarget} means "start
     *  tracking fresh", not "stalled". */
    @Unique
    private BlockPos buildingbridges$oothecaProgressTarget;
    @Unique
    private double buildingbridges$oothecaBestDistanceSqr;
    @Unique
    private int buildingbridges$oothecaProgressTick;

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void buildingbridges$refreshSmallCockroachSize(EntityType<?> entityType, Level level, CallbackInfo ci) {
        // Bridge master off at creation: leave Alex's Mobs' own goals untouched (nothing removed,
        // nothing added). The hitbox override is structural and still applies, so refresh it.
        if (!CockroachConfig.bridgeEnabled()) {
            this.refreshDimensions();
            return;
        }
        // Native centipede avoidance sits at 4, below BreedGoal(2) — a running goal can only be
        // preempted by a strictly lower number, so a roach walking to its mate ignored a closing
        // centipede. Re-register it at 1 beside PanicGoal. Matched by exact class + priority: the
        // native player-avoid at 4 is an anonymous subclass, and BB's own avoids are added below.
        WrappedGoal nativeCentipedeAvoid = null;
        for (WrappedGoal wrapped : this.goalSelector.getAvailableGoals()) {
            if (wrapped.getPriority() == 4 && wrapped.getGoal().getClass() == AvoidEntityGoal.class) {
                nativeCentipedeAvoid = wrapped;
                break;
            }
        }
        if (nativeCentipedeAvoid != null) {
            this.goalSelector.removeGoal(nativeCentipedeAvoid.getGoal());
            this.goalSelector.addGoal(1, new AvoidEntityGoal<>(this, EntityCentipedeHead.class, 16.0F, 1.3D, 1.0D));
        }
        // Both avoids are gated on the bridge master at use time, so turning it off stops them.
        this.goalSelector.addGoal(0, new AvoidEntityGoal<>(this, Spider.class, 10.0F, 1.35D, 1.55D) {
            @Override
            public boolean canUse() {
                return CockroachConfig.bridgeEnabled() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return CockroachConfig.bridgeEnabled() && super.canContinueToUse();
            }
        });
        this.goalSelector.addGoal(0, new AvoidEntityGoal<>(this, Player.class,
                CockroachPheromoneHelper::hasBugPheromones,
                8.0F, 1.45D, 1.65D,
                entity -> entity instanceof Player player && !player.isCreative() && !player.isSpectator()) {
            @Override
            public boolean canUse() {
                return CockroachConfig.bridgeEnabled() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return CockroachConfig.bridgeEnabled() && super.canContinueToUse();
            }
        });
        // Native AnimalAIFleeLight is registered at this same priority 5 by EntityCockroach's own
        // registerGoals(), which the Mob constructor runs via the super(...) call above — strictly
        // before this TAIL inject runs. GoalSelector.availableGoals is a plain LinkedHashSet
        // iterated in insertion order, and WrappedGoal.canBeReplacedBy requires a STRICTLY lower
        // priority number to preempt a running goal, so a same-priority tie never preempts either
        // way: whichever of the two independently rolls true first simply wins the MOVE flag and
        // holds it until its own walk finishes, regardless of insertion order. Leaving both in
        // place would let AnimalAIFleeLight's cruder, !canSeeSky-unaware, doorless light-avoidance
        // hijack MOVE for a real fraction of daytime activations. CockroachDarknessGuiderGoal's
        // Tier 2 (shade sampling) fully supersedes it, so remove the native goal outright instead
        // of leaving the two to race.
        this.goalSelector.removeAllGoals(goal -> goal instanceof AnimalAIFleeLight);
        // Priority 5 sits strictly above native RandomStrollGoal(6)/LookAtPlayerGoal(7)/
        // RandomLookAroundGoal(8), so its potent-mode high roll chance can preempt idle wandering
        // as intended; priorities 0-4 (panic/breed/tempt/avoid) always keep precedence over it
        // regardless. See CockroachDarknessGuiderGoal's class doc.
        this.goalSelector.addGoal(5, new CockroachDarknessGuiderGoal((EntityCockroach) (Object) this));
        // H1 (cockroach-behaviours plan §4.5): threat-avoid goals first, then the two priority-6
        // wander-tier alt-locomotion goals (tie with native RandomStrollGoal, added after it here).
        // These are CockroachThreatAvoidGoal subclasses, never the exact AvoidEntityGoal.class the
        // removal loop above matches on, so ordering relative to that loop doesn't matter.
        CockroachThreats.registerThreatGoals(this, this.goalSelector);
        this.goalSelector.addGoal(6, new CockroachFlightWanderGoal((EntityCockroach) (Object) this));
        this.goalSelector.addGoal(6, new CockroachWallClimbGoal((EntityCockroach) (Object) this));
        this.refreshDimensions();
    }

    // NOTE (refmap/SRG fix): every @Inject/@ModifyConstant below that targets a genuine
    // vanilla-declared override (tick, addAdditionalSaveData, readAdditionalSaveData, travel)
    // uses that method's real SRG name — AM's own compiled EntityCockroach override ships under
    // the SRG name even in the "deobfuscated" dev jar (confirmed via javap against
    // run/mods_raw/alexsmobs-*.jar), so the literal readable name fails to bind at runtime.
    // isDancing/timeUntilNextEgg are AM-original members (never vanilla overrides) and keep
    // their real, readable names. See NaturalistAlligatorNestTargetVetoMixin's javadoc.
    @ModifyConstant(method = {"<init>", "m_8119_"}, constant = @Constant(intValue = 24000), remap = false)
    private int buildingbridges$increaseOothecaChance(int original) {
        return BUILDINGBRIDGES_EGG_TIMER_BASE;
    }

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("HEAD"))
    private void buildingbridges$seekSafeOothecaSite(CallbackInfo ci) {
        if (this.level().isClientSide || this.buildingbridges$burrowBlock != null || this.buildingbridges$isHeldBySpider()
                || !this.isAlive() || this.isBaby()
                || this.timeUntilNextEgg > BUILDINGBRIDGES_EGG_READY_HOLD_TICKS
                || !CockroachConfig.bridgeEnabled()) {
            return;
        }
        // H2 (cockroach-behaviours plan §4.5): no eggs on walls or mid-air — the ootheca window
        // itself vetoes starting an alt mode via buildingbridges$isPursuingBbShelterOrSite, but a
        // roach can still be mid-flight/mid-climb when its egg timer independently expires.
        CockroachMovementState ms = (CockroachMovementState) (Object) this;
        if (ms.buildingbridges$getMoveMode() != CockroachMoveMode.WALK) {
            this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
            return;
        }
        // A5: this HEAD inject runs BEFORE super.tick() (movement) and before AM's own
        // decrement-and-drop check later in the same tick. If that decrement is about to hit <=0
        // THIS tick and the roach's current block can't take an egg right now, pin to HOLD before
        // any of that runs — buildingbridges$rearmDeferredEggTimer (the spawnAtLocation wrap's
        // RETURN-tick backstop) still covers the case where the site becomes invalid later in the
        // very same tick, but there is no reason to reach it when we already know the answer here.
        if (this.timeUntilNextEgg <= 1
                && !CockroachOothecaHelper.canLayOothecaAt(this.level(), this.blockPosition())) {
            this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
            return;
        }
        if (this.buildingbridges$shouldUseVanillaCockroachLogic()) {
            if (this.buildingbridges$shouldRunExiledContainerEntryTick(BUILDINGBRIDGES_EXILED_NEARBY_ENTRY_INTERVAL, 7)
                    && this.buildingbridges$tryEnterNearbyContainerCamp(false)) {
                return;
            }
            this.buildingbridges$clearCustomBehaviorMemory();
            return;
        }
        if (this.buildingbridges$shouldUseSwarmRandomTickLogic()
                && !this.buildingbridges$shouldRunSwarmCustomTick()) {
            this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
            return;
        }

        if (this.buildingbridges$containerCampBlock != null) {
            if (this.buildingbridges$queuedChestOotheca) {
                this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
            }
            return;
        }

        if (this.buildingbridges$chestOothecaExitDelay > 0) {
            this.buildingbridges$chestOothecaExitDelay--;
            this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
            return;
        }
        if (this.buildingbridges$oothecaSearchCooldown > 0) {
            this.buildingbridges$oothecaSearchCooldown--;
        }

        BlockPos current = this.blockPosition();
        if (this.buildingbridges$isCurrentPosSafeOothecaSite(current)) {
            this.buildingbridges$oothecaTarget = null;
            // 1e: hold still on the validated site while the 120-tick timer runs out — otherwise
            // RandomStroll (still eligible for MOVE here) can walk the roach off it mid-hold.
            this.getNavigation().stop();
            if (this.buildingbridges$queuedChestOotheca) {
                this.buildingbridges$queuedChestOotheca = false;
                this.timeUntilNextEgg = 1;
            }
            return;
        }

        if (!this.buildingbridges$isOothecaTargetStillValid()) {
            if (this.buildingbridges$oothecaSearchCooldown > 0) {
                this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
                return;
            }
            this.buildingbridges$oothecaSearchCooldown = BUILDINGBRIDGES_OOTHECA_SEARCH_INTERVAL;
            // A6: reachability-checked, not just best-scored — see buildingbridges$findReachableSafeOothecaSite.
            this.buildingbridges$oothecaTarget = this.buildingbridges$findReachableSafeOothecaSite();
            // Freshly found sites were just validated inside the search — don't re-scan next tick.
            this.buildingbridges$oothecaTargetValidTick = this.tickCount;
            if (this.buildingbridges$oothecaTarget == null) {
                // Failed search — a dry/dark base with no water-adjacent site triggers the
                // heaviest path (the full radius^3 water scan on every otherwise-valid candidate).
                // Back off hard so we don't repeat that whole nested scan every 40 ticks; an
                // egg-ready cockroach with nowhere to lay simply waits longer between attempts.
                // Site selection is unchanged — when a valid site exists it is still found.
                this.buildingbridges$oothecaSearchCooldown = BUILDINGBRIDGES_OOTHECA_FAIL_INTERVAL;
            } else {
                this.buildingbridges$resetOothecaProgress(this.buildingbridges$oothecaTarget);
            }
        }

        if (this.buildingbridges$oothecaTarget != null) {
            if (this.buildingbridges$hasOothecaTargetStalled()) {
                // A6: no progress toward this target in BUILDINGBRIDGES_OOTHECA_STALL_TICKS (e.g. it
                // was reachable at search time and no longer is) — drop it and back off exactly like
                // a failed search, instead of parking against it forever.
                this.buildingbridges$oothecaTarget = null;
                this.buildingbridges$oothecaSearchCooldown = BUILDINGBRIDGES_OOTHECA_FAIL_INTERVAL;
            } else {
                // A6: accuracy-0 path + moveTo(path, speed), not the accuracy-1 xyz overload — a
                // path that merely ends within 1 block of the target no longer counts as arrived.
                Path path = this.getNavigation().createPath(this.buildingbridges$oothecaTarget, 0);
                if (path != null && path.canReach()) {
                    this.getNavigation().moveTo(path, 1.0D);
                }
            }
        }
        this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
    }

    /** A6: resets progress tracking for a newly-adopted ootheca target — see {@link
     *  #buildingbridges$hasOothecaTargetStalled}. */
    @Unique
    private void buildingbridges$resetOothecaProgress(BlockPos target) {
        this.buildingbridges$oothecaProgressTarget = target;
        this.buildingbridges$oothecaBestDistanceSqr = this.blockPosition().distSqr(target);
        this.buildingbridges$oothecaProgressTick = this.tickCount;
    }

    /** A6: true once {@link #buildingbridges$oothecaTarget} has gone {@code
     *  BUILDINGBRIDGES_OOTHECA_STALL_TICKS} ticks without the roach getting any closer to it. A
     *  target that differs from the one progress is currently tracked for (e.g. one just queued by
     *  {@code buildingbridges$queueChestOothecaAfterExit}) starts tracking fresh instead of being
     *  reported as stalled. */
    @Unique
    private boolean buildingbridges$hasOothecaTargetStalled() {
        BlockPos target = this.buildingbridges$oothecaTarget;
        if (!target.equals(this.buildingbridges$oothecaProgressTarget)) {
            this.buildingbridges$resetOothecaProgress(target);
            return false;
        }
        double distanceSqr = this.blockPosition().distSqr(target);
        if (distanceSqr < this.buildingbridges$oothecaBestDistanceSqr) {
            this.buildingbridges$oothecaBestDistanceSqr = distanceSqr;
            this.buildingbridges$oothecaProgressTick = this.tickCount;
            return false;
        }
        return this.tickCount - this.buildingbridges$oothecaProgressTick >= BUILDINGBRIDGES_OOTHECA_STALL_TICKS;
    }

    // A1 fix (Astra review, verified): these two injectors' method targets were reversed — the
    // writer just below (tag.put...) was hooked to readAdditionalSaveData (the LOAD method) and
    // the reader below it (tag.get...) to addAdditionalSaveData (the SAVE method), so neither ever
    // actually ran where it needed to. Swapped; method bodies unchanged.
    @Inject(method = {"addAdditionalSaveData", "m_7380_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$saveContainerCamp(CompoundTag tag, CallbackInfo ci) {
        tag.putBoolean("BuildingBridgesQueuedChestOotheca", this.buildingbridges$queuedChestOotheca);
        tag.putInt("BuildingBridgesChestOothecaExitDelay", this.buildingbridges$chestOothecaExitDelay);
        if (this.buildingbridges$oothecaTarget != null) {
            tag.putBoolean("BuildingBridgesHasOothecaTarget", true);
            tag.putInt("BuildingBridgesOothecaTargetX", this.buildingbridges$oothecaTarget.getX());
            tag.putInt("BuildingBridgesOothecaTargetY", this.buildingbridges$oothecaTarget.getY());
            tag.putInt("BuildingBridgesOothecaTargetZ", this.buildingbridges$oothecaTarget.getZ());
        }
        if (this.buildingbridges$containerCampBlock == null) {
            return;
        }
        tag.putBoolean("BuildingBridgesContainerCamp", true);
        tag.putInt("BuildingBridgesContainerCampX", this.buildingbridges$containerCampBlock.getX());
        tag.putInt("BuildingBridgesContainerCampY", this.buildingbridges$containerCampBlock.getY());
        tag.putInt("BuildingBridgesContainerCampZ", this.buildingbridges$containerCampBlock.getZ());
        tag.putInt("BuildingBridgesContainerCampTicks", this.buildingbridges$containerCampTicks);
        tag.putDouble("BuildingBridgesContainerCampEntityY", this.buildingbridges$containerCampY);
        tag.putInt("BuildingBridgesContainerFoodSlot", this.buildingbridges$containerFoodSlot);
        tag.putInt("BuildingBridgesContainerNoFoodTicks", this.buildingbridges$containerNoFoodTicks);
        tag.putInt("BuildingBridgesContainerMaintenanceTicks", this.buildingbridges$containerMaintenanceTicks);
        if (this.buildingbridges$containerEntryFace != null) {
            tag.putString("BuildingBridgesContainerEntryFace", this.buildingbridges$containerEntryFace.getName());
        }
        tag.putBoolean("BuildingBridgesContainerWasInvisible", this.buildingbridges$containerCampWasInvisible);
        tag.putBoolean("BuildingBridgesContainerWasNoAi", this.buildingbridges$containerCampWasNoAi);
        tag.putBoolean("BuildingBridgesContainerWasNoPhysics", this.buildingbridges$containerCampWasNoPhysics);
        tag.putBoolean("BuildingBridgesContainerEmergencyShelter", this.buildingbridges$containerCampEmergencyShelter);
    }

    @Inject(method = {"readAdditionalSaveData", "m_7378_"}, remap = false, at = @At("TAIL"))
    private void buildingbridges$loadContainerCamp(CompoundTag tag, CallbackInfo ci) {
        this.buildingbridges$queuedChestOotheca = tag.getBoolean("BuildingBridgesQueuedChestOotheca");
        this.buildingbridges$chestOothecaExitDelay = tag.getInt("BuildingBridgesChestOothecaExitDelay");
        if (tag.getBoolean("BuildingBridgesHasOothecaTarget")) {
            this.buildingbridges$oothecaTarget = new BlockPos(
                    tag.getInt("BuildingBridgesOothecaTargetX"),
                    tag.getInt("BuildingBridgesOothecaTargetY"),
                    tag.getInt("BuildingBridgesOothecaTargetZ")
            );
            // A2: oothecaTargetValidTick is @Unique/transient (never saved) — explicitly stamp it
            // "never validated" rather than trust its fresh-instance default, so
            // isOothecaTargetStillValid's MIN_VALUE guard forces a real re-check on this roach's
            // next tick instead of trusting a loaded target forever.
            this.buildingbridges$oothecaTargetValidTick = Integer.MIN_VALUE;
        } else {
            this.buildingbridges$oothecaTarget = null;
        }
        if (!tag.getBoolean("BuildingBridgesContainerCamp")) {
            return;
        }
        this.buildingbridges$containerCampBlock = new BlockPos(
                tag.getInt("BuildingBridgesContainerCampX"),
                tag.getInt("BuildingBridgesContainerCampY"),
                tag.getInt("BuildingBridgesContainerCampZ")
        );
        this.buildingbridges$containerCampTicks = tag.getInt("BuildingBridgesContainerCampTicks");
        this.buildingbridges$containerCampY = tag.getDouble("BuildingBridgesContainerCampEntityY");
        this.buildingbridges$containerFoodSlot = tag.getInt("BuildingBridgesContainerFoodSlot");
        this.buildingbridges$containerNoFoodTicks = tag.getInt("BuildingBridgesContainerNoFoodTicks");
        this.buildingbridges$containerMaintenanceTicks = tag.getInt("BuildingBridgesContainerMaintenanceTicks");
        this.buildingbridges$containerEntryFace = Direction.byName(tag.getString("BuildingBridgesContainerEntryFace"));
        this.buildingbridges$containerCampWasInvisible = tag.getBoolean("BuildingBridgesContainerWasInvisible");
        this.buildingbridges$containerCampWasNoAi = tag.getBoolean("BuildingBridgesContainerWasNoAi");
        this.buildingbridges$containerCampWasNoPhysics = tag.getBoolean("BuildingBridgesContainerWasNoPhysics");
        this.buildingbridges$containerCampEmergencyShelter = tag.getBoolean("BuildingBridgesContainerEmergencyShelter");
        this.setInvisible(true);
        this.setNoAi(true);
        this.noPhysics = true;
        this.setPersistenceRequired();
    }

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("HEAD"), cancellable = true)
    private void buildingbridges$tickContainerCampOnly(CallbackInfo ci) {
        if (this.buildingbridges$containerCampBlock == null && this.buildingbridges$burrowBlock == null) {
            return;
        }
        // Bridge master off: release the roach instead of cancelling its tick, otherwise a camper
        // stays invisible, AI-less and non-solid forever. Not cancelled, so it moves on this tick.
        if (!CockroachConfig.bridgeEnabled()) {
            if (this.buildingbridges$containerCampBlock != null) {
                this.buildingbridges$exitContainerCamp(false, false);
            } else {
                this.buildingbridges$ejectFromBurrow(false);
            }
            return;
        }
        if (this.buildingbridges$containerCampBlock == null) {
            return;
        }

        this.buildingbridges$tickContainerCamp();
        ci.cancel();
    }

    /**
     * Fix 1d: the ONLY {@code spawnAtLocation(ItemLike)} call in AM's {@code tick()} — the egg
     * drop root cause (see the plan's Fix 1). Never calls {@code original}: an egg leaves a roach
     * only as a placed/stacked block ({@link CockroachOothecaHelper#tryLayOothecaAt}) on a
     * canonical site, never as a loose {@code ItemEntity}. AM's own gate already restricts this
     * call to the server side (its {@code tick()} checks {@code !level().isClientSide} before
     * ever reaching this call), so no client-side branch is needed here.
     */
    @WrapOperation(method = {"tick", "m_8119_"}, remap = false, at = @At(value = "INVOKE",
            target = "Lcom/github/alexthe666/alexsmobs/entity/EntityCockroach;spawnAtLocation(Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;", remap = true))
    private ItemEntity buildingbridges$gateOothecaDrop(EntityCockroach roach, ItemLike item, Operation<ItemEntity> original) {
        // Bridge master off: Alex's Mobs drops its own egg item as it does without the bridge.
        if (!CockroachConfig.bridgeEnabled()) {
            return original.call(roach, item);
        }
        if (this.level() instanceof ServerLevel serverLevel
                && CockroachOothecaHelper.tryLayOothecaAt(serverLevel, this.blockPosition())) {
            return null;
        }
        // No canonical site here right now (the HEAD pre-gate above should normally have caught
        // this first) — defer instead of losing the egg; buildingbridges$rearmDeferredEggTimer
        // below re-pins the timer at RETURN, same tick.
        this.buildingbridges$eggDeferred = true;
        return null;
    }

    /**
     * A5: restores {@code timeUntilNextEgg} to the hold value when {@link
     * #buildingbridges$gateOothecaDrop} deferred an egg this tick — AM's own code resets the timer
     * unconditionally right after {@code spawnAtLocation} returns, so without this the egg would
     * simply be lost (timer already reset, no block ever placed). MUST run BEFORE {@link
     * #buildingbridges$assistHorizontalGapPassage}, which can start a container camp / reserve
     * store — Mixin applies same-point injectors in declaration order, so this is declared above
     * it in the file for exactly that reason.
     */
    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("RETURN"))
    private void buildingbridges$rearmDeferredEggTimer(CallbackInfo ci) {
        if (this.buildingbridges$eggDeferred) {
            this.buildingbridges$eggDeferred = false;
            this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
        }
    }

    @Inject(method = {"tick", "m_8119_"}, remap = false, at = @At("RETURN"))
    private void buildingbridges$assistHorizontalGapPassage(CallbackInfo ci) {
        if (this.level().isClientSide || this.buildingbridges$isHeldBySpider() || !this.isAlive()
                || !CockroachConfig.bridgeEnabled()) {
            return;
        }
        if (this.buildingbridges$shouldUseVanillaCockroachLogic()) {
            if (this.buildingbridges$shouldRunExiledContainerEntryTick(BUILDINGBRIDGES_EXILED_TOUCHED_ENTRY_INTERVAL, 0)
                    && this.buildingbridges$tryEnterTouchedContainerCamp(false)) {
                return;
            }
            this.buildingbridges$clearCustomBehaviorMemory();
            return;
        }
        // H3 (cockroach-behaviours plan §4.5): the state mixin owns forced drops; nothing here may
        // push an alt-moving (CLIMB/FLY) roach.
        CockroachMovementState ms = (CockroachMovementState) (Object) this;
        if (ms.buildingbridges$getMoveMode() != CockroachMoveMode.WALK) {
            return;
        }
        if (this.buildingbridges$tryEnterTouchedContainerCamp(false)) {
            return;
        }
        // H3b (cockroach-behaviours plan §4.5): bed hiding, right after the touched-container
        // attempt already failed for this roach this tick.
        if (CockroachBedHide.tryEnterTouchedBed(this, this.buildingbridges$isEmergencyContainerShelter())) {
            return;
        }
        if (this.buildingbridges$shouldUseSwarmRandomTickLogic()
                && !this.buildingbridges$shouldRunSwarmCustomTick()) {
            return;
        }

        if (this.buildingbridges$climbSuppressTicks > 0) {
            this.buildingbridges$climbSuppressTicks--;
        }

        if (this.buildingbridges$fleeBugPheromoneSources()) {
            return;
        }

        if (this.buildingbridges$seekEmergencyContainerShelter()) {
            return;
        }

        if (this.buildingbridges$seekShelterFromLight()) {
            return;
        }

        if (this.buildingbridges$containerCampBlock != null) {
            this.buildingbridges$tickContainerCamp();
            return;
        }

        // Courting (love mode): don't start a new burrow/gap squeeze that would pull the pair
        // apart before BreedGoal's adjacency timer completes. An active session still finishes.
        if (this.buildingbridges$burrowBlock == null && this.isInLove()) {
            return;
        }

        if (this.buildingbridges$burrowBlock == null) {
            if (this.buildingbridges$passageSearchCooldown > 0) {
                this.buildingbridges$passageSearchCooldown--;
                return;
            }
            this.buildingbridges$passageSearchCooldown = BUILDINGBRIDGES_PASSAGE_SEARCH_INTERVAL;
        }

        this.buildingbridges$tickBurrowSession();
        if (this.buildingbridges$containerCampBlock != null) {
            this.buildingbridges$tickContainerCamp();
            return;
        }

        BlockPos burrowBlock = this.buildingbridges$burrowBlock;
        Vec3 gapTarget = burrowBlock == null
                ? CockroachGapNavigation.findPassageTarget(this)
                : CockroachGapNavigation.getExitTarget(burrowBlock, this.buildingbridges$burrowExitFace);
        if (gapTarget == null) {
            return;
        }

        if (burrowBlock != null) {
            this.setPos(this.getX(), this.buildingbridges$burrowY, this.getZ());
        }

        Vec3 toGap = gapTarget.subtract(this.position()).multiply(1.0D, 0.0D, 1.0D);
        double distanceSqr = toGap.lengthSqr();
        if (distanceSqr < 1.0E-4D || distanceSqr > 2.25D) {
            return;
        }

        Vec3 motion = this.getDeltaMovement();
        Vec3 assist = toGap.normalize().scale(burrowBlock == null
                ? BUILDINGBRIDGES_GAP_ASSIST_ACCELERATION
                : BUILDINGBRIDGES_BURROW_ASSIST_ACCELERATION);
        Vec3 horizontal = new Vec3(motion.x + assist.x, 0.0D, motion.z + assist.z);
        double horizontalSpeed = horizontal.length();
        double maxSpeed = burrowBlock == null
                ? BUILDINGBRIDGES_GAP_ASSIST_MAX_SPEED
                : BUILDINGBRIDGES_BURROW_ASSIST_MAX_SPEED;
        if (horizontalSpeed > maxSpeed) {
            horizontal = horizontal.normalize().scale(maxSpeed);
        }

        this.setDeltaMovement(horizontal.x, burrowBlock == null ? motion.y : 0.0D, horizontal.z);

        if (burrowBlock != null && this.tickCount % 4 == 0 && this.level() instanceof ServerLevel serverLevel) {
            BlockState state = serverLevel.getBlockState(burrowBlock);
            serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    burrowBlock.getX() + 0.5D, burrowBlock.getY() + 0.5D, burrowBlock.getZ() + 0.5D,
                    8, 0.55D, 0.55D, 0.55D, 0.02D);
        }
    }

    @Unique
    private boolean buildingbridges$fleeBugPheromoneSources() {
        Vec3 source = CockroachPheromoneHelper.findBugPheromoneSourceNearby(this, 8.0D);
        if (source == null) {
            return false;
        }

        if (this.buildingbridges$containerCampBlock != null) {
            this.buildingbridges$exitContainerCamp(true, false);
        }
        this.buildingbridges$clearBurrow();
        Vec3 away = this.position().subtract(source).multiply(1.0D, 0.0D, 1.0D);
        if (away.lengthSqr() < 1.0E-4D) {
            away = Vec3.directionFromRotation(0.0F, this.getYRot()).reverse();
        }
        Vec3 target = this.position().add(away.normalize().scale(8.0D));
        this.getNavigation().moveTo(target.x, this.getY(), target.z, 1.55D);
        Vec3 motion = this.getDeltaMovement();
        Vec3 push = away.normalize().scale(0.08D);
        this.setDeltaMovement(motion.x + push.x, motion.y, motion.z + push.z);
        return true;
    }

    @Unique
    private boolean buildingbridges$seekShelterFromLight() {
        if (this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null
                || this.isDancing() || this.isInLove()
                || !buildingbridges$isScaredByLight(this.level(), this.blockPosition())) {
            this.buildingbridges$lightShelterTarget = null;
            return false;
        }

        if (this.buildingbridges$lightShelterSearchCooldown > 0) {
            this.buildingbridges$lightShelterSearchCooldown--;
        }

        if (this.buildingbridges$lightShelterTarget == null
                || !this.buildingbridges$isUsableLightShelter(this.buildingbridges$lightShelterTarget)) {
            if (this.buildingbridges$lightShelterSearchCooldown > 0) {
                // No shelter target yet and still on cooldown before the next search — mirror
                // vanilla AnimalAIFleeLight's canUse()==false-when-no-shelter behaviour instead of
                // nudging with a raw per-tick velocity push (that push never engaged the
                // nav/moveControl pipeline, so the entity drifted without turning to face its
                // motion or playing a walk animation). Fall through to whatever lower-priority
                // logic is next.
                return false;
            }
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            BlockPos found = this.buildingbridges$findLightShelter();
            // #4a: a fresh DARK-BLOCK find while the roach is sun-exposed belongs to
            // CockroachDarknessGuiderGoal, not this routine light-avoidance path — claiming it here
            // held lightShelterTarget != null and vetoed the guider (buildingbridges$
            // isPursuingBbShelterOrSite) indefinitely even when it never made progress. A container
            // find is unaffected: the guider never targets storage blocks.
            // H5d (cockroach-behaviours plan §4.5): a storage container OR a hideable bed are
            // treated identically here — neither is the guider's business.
            if (found != null && buildingbridges$isSunExposedForLightShelter()
                    && !CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), found)
                    && !CockroachBedHide.isHideableBed(this.level(), found)) {
                found = null;
            }
            // #4b: an unreachable find is the same as "not found" — never hold a target this roach
            // cannot actually path to.
            if (found != null && !this.buildingbridges$isLightShelterTargetReachable(found)) {
                found = null;
            }
            this.buildingbridges$lightShelterTarget = found;
            if (found != null) {
                this.buildingbridges$resetLightShelterProgress(found);
            }
        }

        if (this.buildingbridges$lightShelterTarget == null) {
            // Search just ran and still found no reachable shelter — same as above, do not jitter.
            return false;
        }

        // #4a: also release an already-held dark-block target the instant the roach becomes
        // sun-exposed mid-pursuit (e.g. it steps out from under cover) — same reasoning as above.
        // H5d (cockroach-behaviours plan §4.5): same container-or-bed treatment as the #4a find
        // above, for an already-held target.
        if (buildingbridges$isSunExposedForLightShelter()
                && !CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), this.buildingbridges$lightShelterTarget)
                && !CockroachBedHide.isHideableBed(this.level(), this.buildingbridges$lightShelterTarget)) {
            this.buildingbridges$lightShelterTarget = null;
            return false;
        }

        if (this.buildingbridges$tryEnterLightShelterContainer(this.buildingbridges$lightShelterTarget)) {
            this.buildingbridges$lightShelterTarget = null;
            return true;
        }

        // #4c: dropped the same way a stalled ootheca target is — see
        // buildingbridges$hasLightShelterTargetStalled.
        if (this.buildingbridges$hasLightShelterTargetStalled()) {
            this.buildingbridges$lightShelterTarget = null;
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            return false;
        }

        int repathInterval = this.buildingbridges$shouldUseSwarmRandomTickLogic()
                ? BUILDINGBRIDGES_SWARM_REPATH_INTERVAL
                : BUILDINGBRIDGES_LIGHT_SHELTER_REPATH_INTERVAL;
        if (this.tickCount % repathInterval == 0 || this.getNavigation().isDone()) {
            // Fix 3a: container target vs plain dark-block target get their own, slower speeds —
            // the flat 1.65D was the "race to it far too fast" complaint.
            // H5d (cockroach-behaviours plan §4.5): a hideable bed gets the container speed too.
            double speed = CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), this.buildingbridges$lightShelterTarget)
                    || CockroachBedHide.isHideableBed(this.level(), this.buildingbridges$lightShelterTarget)
                    ? BUILDINGBRIDGES_CONTAINER_APPROACH_SPEED
                    : BUILDINGBRIDGES_DARK_SHELTER_APPROACH_SPEED;
            // #4: accuracy-0 path + moveTo(path, speed), not the accuracy-1 xyz overload — mirrors
            // the ootheca A6 fix so "arrived" means actually at the target block, not merely within
            // 1 block of it.
            // H5f (cockroach-behaviours plan §4.5): beds aren't pathfindable — route through the
            // nearest free floor cell instead of the bed block itself.
            Path path = this.getNavigation().createPath(
                    CockroachBedHide.pathTargetFor(this.level(), this.buildingbridges$lightShelterTarget, this.position()), 0);
            if (path == null || !path.canReach()) {
                // Target went unreachable mid-pursuit: drop it now rather than re-running createPath
                // every tick (isDone() stays true) until the stall timeout fires.
                this.buildingbridges$lightShelterTarget = null;
                this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
                return false;
            }
            this.getNavigation().moveTo(path, speed);
        }
        return true;
    }

    /** #4a: "sun-exposed" per the plan's Fix 4a — full daylight AND the roach's own block can see
     *  the sky (one leaf/roof block overhead already ends it). Mirrors {@code
     *  CockroachDarknessGuiderGoal#isSunExposed}; duplicated rather than shared because that method
     *  is private and this mixin does not otherwise reach into the goal. Distinct from {@link
     *  #buildingbridges$isScaredByLight}, which reads raw sky light and is also true at night under
     *  open sky — that gate is unchanged and out of scope here. */
    @Unique
    private boolean buildingbridges$isSunExposedForLightShelter() {
        return this.level().isDay() && this.level().canSeeSky(this.blockPosition());
    }

    /** #4b: a light-shelter find (dark block or container) this roach cannot actually path to is
     *  worthless — require an accuracy-0 path that {@link Path#canReach()} before ever holding it. */
    @Unique
    private boolean buildingbridges$isLightShelterTargetReachable(BlockPos target) {
        // H5f (cockroach-behaviours plan §4.5): beds aren't pathfindable — route through the
        // nearest free floor cell instead of the bed block itself.
        Path path = this.getNavigation().createPath(
                CockroachBedHide.pathTargetFor(this.level(), target, this.position()), 0);
        return path != null && path.canReach();
    }

    /** #4c: resets progress tracking for a newly-held light-shelter target — mirrors {@link
     *  #buildingbridges$resetOothecaProgress}. */
    @Unique
    private void buildingbridges$resetLightShelterProgress(BlockPos target) {
        this.buildingbridges$lightShelterProgressTarget = target;
        this.buildingbridges$lightShelterBestDistance = Math.sqrt(this.blockPosition().distSqr(target));
        this.buildingbridges$lightShelterProgressTick = this.tickCount;
    }

    /** #4c: true once {@link #buildingbridges$lightShelterTarget} has gone {@link
     *  #BUILDINGBRIDGES_LIGHT_SHELTER_STALL_TICKS} ticks without the roach closing at least {@link
     *  #BUILDINGBRIDGES_LIGHT_SHELTER_STALL_DISTANCE} blocks on it — e.g. a target that was
     *  reachable at search time and no longer is. Mirrors {@link
     *  #buildingbridges$hasOothecaTargetStalled}; shared by both {@code seekShelterFromLight} and
     *  {@code seekEmergencyContainerShelter} since they drive the same target field. */
    @Unique
    private boolean buildingbridges$hasLightShelterTargetStalled() {
        BlockPos target = this.buildingbridges$lightShelterTarget;
        if (!target.equals(this.buildingbridges$lightShelterProgressTarget)) {
            this.buildingbridges$resetLightShelterProgress(target);
            return false;
        }
        double distance = Math.sqrt(this.blockPosition().distSqr(target));
        if (distance <= this.buildingbridges$lightShelterBestDistance - BUILDINGBRIDGES_LIGHT_SHELTER_STALL_DISTANCE) {
            this.buildingbridges$lightShelterBestDistance = distance;
            this.buildingbridges$lightShelterProgressTick = this.tickCount;
            return false;
        }
        return this.tickCount - this.buildingbridges$lightShelterProgressTick >= BUILDINGBRIDGES_LIGHT_SHELTER_STALL_TICKS;
    }

    @Unique
    private BlockPos buildingbridges$findLightShelter() {
        BlockPos origin = this.blockPosition();
        String cacheKey = buildingbridges$lightShelterCacheKey(this.level(), origin);
        long gameTime = this.level().getGameTime();
        LightShelterCache cache = BUILDINGBRIDGES_LIGHT_SHELTER_CACHE.get(cacheKey);
        if (cache != null && cache.expiresAt() > gameTime
                && (cache.target() == null || this.buildingbridges$isUsableLightShelter(cache.target()))) {
            return cache.target();
        }

        BlockPos bestContainer = null;
        int bestContainerScore = Integer.MIN_VALUE;
        BlockPos bestDarkBlock = null;
        int bestDarkBlockScore = Integer.MIN_VALUE;

        int radius = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_RADIUS;
        int verticalRadius = BUILDINGBRIDGES_LIGHT_SHELTER_VERTICAL_RADIUS;
        for (BlockPos candidate : BlockPos.betweenClosed(
                origin.offset(-radius, -verticalRadius, -radius),
                origin.offset(radius, verticalRadius, radius))) {
            if (CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), candidate)
                    && this.buildingbridges$hasContainerCampEntry(candidate, true)
                    && CockroachOothecaHelper.countContainerCockroaches(this.level(), candidate)
                    < CockroachConfig.CONTAINER_MAX_POPULATION.get()) {
                int score = 1000 - (int) candidate.distSqr(origin)
                        - buildingbridges$lightAt(this.level(), candidate) * 4;
                if (score > bestContainerScore) {
                    bestContainerScore = score;
                    bestContainer = candidate.immutable();
                }
                continue;
            } else if (CockroachBedHide.isHideableBed(this.level(), candidate)) {
                // H5a (cockroach-behaviours plan §4.5): beds compete in the SAME best-container slot
                // at base 900 (containers keep 1000, so a similarly close container still wins).
                int score = 900 - (int) candidate.distSqr(origin)
                        - buildingbridges$lightAt(this.level(), candidate) * 4;
                if (score > bestContainerScore) {
                    bestContainerScore = score;
                    bestContainer = candidate.immutable();
                }
                continue;
            }

            if (!buildingbridges$isDarkLightShelter(this.level(), candidate)) {
                continue;
            }

            int darkness = BUILDINGBRIDGES_DARK_SHELTER_THRESHOLD - buildingbridges$lightAt(this.level(), candidate);
            int shelter = CockroachOothecaHelper.shelterScore(this.level(), candidate);
            int score = darkness * 12 + shelter * 6 - (int) candidate.distSqr(origin);
            if (score > bestDarkBlockScore) {
                bestDarkBlockScore = score;
                bestDarkBlock = candidate.immutable();
            }
        }

        BlockPos target = bestContainer != null ? bestContainer : bestDarkBlock;
        BUILDINGBRIDGES_LIGHT_SHELTER_CACHE.put(cacheKey,
                new LightShelterCache(gameTime + BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_TICKS, target));
        if (BUILDINGBRIDGES_LIGHT_SHELTER_CACHE.size() > 512) {
            BUILDINGBRIDGES_LIGHT_SHELTER_CACHE.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= gameTime);
        }
        return target;
    }

    @Unique
    private boolean buildingbridges$isUsableLightShelter(BlockPos pos) {
        return CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), pos)
                || buildingbridges$isDarkLightShelter(this.level(), pos)
                // H5b (cockroach-behaviours plan §4.5).
                || CockroachBedHide.isHideableBed(this.level(), pos);
    }

    @Unique
    private BlockPos buildingbridges$findEmergencyContainerShelter() {
        BlockPos origin = this.blockPosition();
        int radius = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_RADIUS;
        int verticalRadius = BUILDINGBRIDGES_LIGHT_SHELTER_VERTICAL_RADIUS;
        BlockPos best = null;
        int bestScore = Integer.MIN_VALUE;

        for (BlockPos candidate : BlockPos.betweenClosed(
                origin.offset(-radius, -verticalRadius, -radius),
                origin.offset(radius, verticalRadius, radius))) {
            if (CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), candidate)
                    && this.buildingbridges$hasContainerCampEntry(candidate, true)
                    && CockroachOothecaHelper.countContainerCockroaches(this.level(), candidate)
                    < CockroachConfig.CONTAINER_MAX_POPULATION.get()) {
                int score = 1000 - (int) candidate.distSqr(origin)
                        - buildingbridges$lightAt(this.level(), candidate) * 4;
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate.immutable();
                }
                continue;
            }
            // H5c (cockroach-behaviours plan §4.5): beds accepted as emergency-shelter candidates
            // too, at the same base-900 score as findLightShelter's H5a slot.
            if (CockroachBedHide.isHideableBed(this.level(), candidate)) {
                int score = 900 - (int) candidate.distSqr(origin)
                        - buildingbridges$lightAt(this.level(), candidate) * 4;
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate.immutable();
                }
            }
        }
        return best;
    }

    @Unique
    private boolean buildingbridges$tryEnterLightShelterContainer(BlockPos pos) {
        // H5g (cockroach-behaviours plan §4.5): a bed target is deliberate entry, not a container
        // camp — hand off to CockroachBedHide entirely.
        if (CockroachBedHide.isHideableBed(this.level(), pos)) {
            return CockroachBedHide.tryEnterBed(this, pos, this.buildingbridges$isEmergencyContainerShelter());
        }
        if (!CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), pos)) {
            return false;
        }
        if (this.distanceToSqr(pos.getX() + 0.5D, this.getY(), pos.getZ() + 0.5D) > 2.25D) {
            return false;
        }
        if (!this.buildingbridges$hasContainerCampEntry(pos, true)
                || !this.buildingbridges$canEnterContainerCamp(pos)) {
            return false;
        }
        this.buildingbridges$startContainerCamp(pos, true);
        return true;
    }

    @Unique
    private boolean buildingbridges$shouldStayInEmergencyLightShelter(BlockPos campBlock) {
        this.buildingbridges$containerNoFoodTicks += Math.max(1, CockroachConfig.CONTAINER_MAINTENANCE_INTERVAL.get());
        if (this.buildingbridges$containerNoFoodTicks < CockroachConfig.CONTAINER_NO_FOOD_EXIT_TICKS.get()) {
            return true;
        }

        if (buildingbridges$isScaredByLight(this.level(), campBlock)) {
            this.buildingbridges$containerNoFoodTicks = CockroachConfig.CONTAINER_NO_FOOD_EXIT_TICKS.get();
            return true;
        }

        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(this.level(), campBlock)) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos exit = containerPos.relative(direction);
                if (buildingbridges$isDarkLightShelter(this.level(), exit)) {
                    return false;
                }
            }
        }
        return buildingbridges$isScaredByLight(this.level(), this.blockPosition());
    }

    @Inject(method = {"travel", "m_7023_"}, remap = false, at = @At("HEAD"))
    private void buildingbridges$enableBurrowCollision(Vec3 travelVector, CallbackInfo ci) {
        this.buildingbridges$wasNoPhysics = this.noPhysics;
        if (this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null) {
            this.noPhysics = true;
        }
    }

    @Inject(method = {"travel", "m_7023_"}, remap = false, at = @At("RETURN"))
    private void buildingbridges$restoreBurrowCollision(Vec3 travelVector, CallbackInfo ci) {
        this.noPhysics = this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null
                || this.buildingbridges$wasNoPhysics;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (this.level() instanceof ServerLevel serverLevel) {
            CockroachSwarmPressure.increment(serverLevel);
        }
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (this.level() instanceof ServerLevel serverLevel) {
            CockroachSwarmPressure.decrement(serverLevel);
        }
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new CockroachGapNavigation(this, level);
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions size = this.isDancing()
                ? BUILDINGBRIDGES_COCKROACH_DANCE_SIZE
                : BUILDINGBRIDGES_COCKROACH_CRAWL_SIZE;
        return size.scale(this.getScale());
    }

    @Override
    public boolean buildingbridges$isBurrowing() {
        return this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null;
    }

    @Override
    public boolean buildingbridges$isHeldBySpider() {
        return this.buildingbridges$heldBySpider != null && this.buildingbridges$heldBySpider.isAlive();
    }

    @Override
    public void buildingbridges$setHeldBySpider(LivingEntity spider) {
        this.buildingbridges$heldBySpider = spider;
        if (spider != null) {
            // H6 (cockroach-behaviours plan §4.5): spider = any predator holder (cats too).
            // NoGravity must never survive into a held roach the way it must never survive into a
            // container-camp store — force WALK before anything else runs.
            CockroachMovementState ms = (CockroachMovementState) (Object) this;
            ms.buildingbridges$forceWalk();
            this.buildingbridges$clearBurrow();
            this.buildingbridges$clearContainerCamp();
            this.getNavigation().stop();
        }
    }

    @Override
    public boolean onClimbable() {
        if (this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null
                || this.buildingbridges$climbSuppressTicks > 0) {
            return false;
        }
        return super.onClimbable();
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        if (this.buildingbridges$containerCampBlock != null) {
            return false;
        }
        return super.removeWhenFarAway(distanceToClosestPlayer);
    }

    @Override
    public boolean requiresCustomPersistence() {
        if (this.buildingbridges$containerCampBlock != null || this.buildingbridges$queuedChestOotheca) {
            return true;
        }
        return super.requiresCustomPersistence();
    }

    @Override
    public boolean buildingbridges$isPursuingBbShelterOrSite() {
        // Everything here is already O(1)/memoised (see each check's own javadoc) — cheap enough
        // for CockroachDarknessGuiderGoal to call on every idle roll. Covers both directions of
        // the tick-order clobber risk between this mixin's own HEAD/RETURN moveTo(...) calls and
        // the goal selector: the RETURN-tick shelter/flee logic (isEmergencyContainerShelter, or a
        // light/emergency shelter target actually held — NOT isScaredByLight, which reads raw sky
        // light and so is true under any open sky, day or night, and would veto the guider exactly
        // where it is needed) and the HEAD-tick ootheca-site seek (the egg-ready window, gated the
        // same way buildingbridges$seekSafeOothecaSite gates it — not camping, since a camping
        // roach's tick is cancelled outright and never reaches the goal selector at all).
        return this.buildingbridges$isEmergencyContainerShelter()
                || this.buildingbridges$lightShelterTarget != null
                // Egg-ready only vetoes while the ootheca logic actually owns movement: walking to a
                // found site, or standing on a safe one while the timer runs out. seekSafeOothecaSite
                // re-pins the timer at the hold value whenever no site exists (often forever in a dry
                // base), so gating on the timer alone would switch the guider off for good.
                || (this.timeUntilNextEgg <= BUILDINGBRIDGES_EGG_READY_HOLD_TICKS
                        && this.buildingbridges$containerCampBlock == null
                        && (this.buildingbridges$oothecaTarget != null
                                || this.buildingbridges$isCurrentPosSafeOothecaSite(this.blockPosition())));
    }

    @Override
    public boolean buildingbridges$isCampingInContainerAt(BlockPos pos) {
        return this.buildingbridges$containerCampBlock != null && this.buildingbridges$containerCampBlock.equals(pos);
    }

    @Override
    public void buildingbridges$enterContainerCamp(BlockPos pos) {
        this.buildingbridges$startContainerCamp(pos);
    }

    @Override
    public void buildingbridges$ejectFromContainerCamp(boolean frantic) {
        this.buildingbridges$exitContainerCamp(frantic, false);
    }

    @Override
    public void buildingbridges$clearContainerCampForRespawn() {
        this.buildingbridges$clearContainerCamp();
    }

    @Unique
    private boolean buildingbridges$tryEnterNearbyContainerCamp(boolean emergencyOnly) {
        BlockPos candidate = CockroachGapNavigation.findBurrowBlock(this);
        if (candidate == null) {
            return false;
        }
        boolean emergencyShelter = this.buildingbridges$isEmergencyContainerShelter();
        if (emergencyOnly && !emergencyShelter) {
            return false;
        }
        if (!this.buildingbridges$hasContainerCampEntry(candidate, emergencyShelter)
                || !this.buildingbridges$canEnterContainerCamp(candidate)) {
            return false;
        }
        this.buildingbridges$startContainerCamp(candidate, emergencyShelter);
        return true;
    }

    @Unique
    private boolean buildingbridges$tryEnterTouchedContainerCamp(boolean emergencyOnly) {
        if (this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null) {
            return false;
        }
        AABB bounds = this.getBoundingBox().inflate(0.18D, 0.08D, 0.18D);
        boolean emergencyShelter = this.buildingbridges$isEmergencyContainerShelter();
        if (emergencyOnly && !emergencyShelter) {
            return false;
        }
        // Courting roaches only take a container when it is a genuine emergency.
        if (!emergencyShelter && this.isInLove()) {
            return false;
        }

        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ);
        for (BlockPos check : BlockPos.betweenClosed(min, max)) {
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), check)) {
                continue;
            }
            BlockPos candidate = check.immutable();
            if (!this.buildingbridges$hasContainerCampEntry(candidate, emergencyShelter)
                    || !this.buildingbridges$canEnterContainerCamp(candidate)) {
                continue;
            }
            this.buildingbridges$startContainerCamp(candidate, emergencyShelter);
            return true;
        }
        return false;
    }

    @Unique
    private boolean buildingbridges$seekEmergencyContainerShelter() {
        if (!this.buildingbridges$isEmergencyContainerShelter()) {
            return false;
        }
        if (this.buildingbridges$tryEnterTouchedContainerCamp(true)) {
            return true;
        }
        if (this.buildingbridges$lightShelterSearchCooldown > 0) {
            this.buildingbridges$lightShelterSearchCooldown--;
        }
        // H5e (cockroach-behaviours plan §4.5): accept a held bed target like a container.
        if (this.buildingbridges$lightShelterTarget == null
                || !(CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), this.buildingbridges$lightShelterTarget)
                        || CockroachBedHide.isHideableBed(this.level(), this.buildingbridges$lightShelterTarget))) {
            if (this.buildingbridges$lightShelterSearchCooldown > 0) {
                return false;
            }
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            // #4b: an unreachable find is the same as "not found", same reasoning as
            // seekShelterFromLight (no #4a sun check here — this target is always a container or bed).
            BlockPos found = this.buildingbridges$findEmergencyContainerShelter();
            if (found != null && !this.buildingbridges$isLightShelterTargetReachable(found)) {
                found = null;
            }
            this.buildingbridges$lightShelterTarget = found;
            if (found != null) {
                this.buildingbridges$resetLightShelterProgress(found);
            }
        }
        if (this.buildingbridges$lightShelterTarget == null) {
            return false;
        }
        if (this.buildingbridges$tryEnterLightShelterContainer(this.buildingbridges$lightShelterTarget)) {
            this.buildingbridges$lightShelterTarget = null;
            return true;
        }
        // #4c: same no-progress drop as seekShelterFromLight — a genuine emergency target that
        // stops being reachable (e.g. the container gets walled off) must not be parked against
        // forever either.
        if (this.buildingbridges$hasLightShelterTargetStalled()) {
            this.buildingbridges$lightShelterTarget = null;
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            return false;
        }
        int repathInterval = this.buildingbridges$shouldUseSwarmRandomTickLogic()
                ? BUILDINGBRIDGES_SWARM_REPATH_INTERVAL
                : BUILDINGBRIDGES_LIGHT_SHELTER_REPATH_INTERVAL;
        if (this.tickCount % repathInterval == 0 || this.getNavigation().isDone()) {
            // Fix 3a: genuine emergency (spider/fire/attacker/pheromone) — keeps the fastest of the
            // three speeds, unlike routine light-avoidance above.
            // #4: accuracy-0 path + moveTo(path, speed), not the accuracy-1 xyz overload.
            // H5f (cockroach-behaviours plan §4.5): beds aren't pathfindable — route through the
            // nearest free floor cell instead of the bed block itself.
            Path path = this.getNavigation().createPath(
                    CockroachBedHide.pathTargetFor(this.level(), this.buildingbridges$lightShelterTarget, this.position()), 0);
            if (path == null || !path.canReach()) {
                // Target went unreachable mid-pursuit: drop it now rather than re-running createPath
                // every tick (isDone() stays true) until the stall timeout fires.
                this.buildingbridges$lightShelterTarget = null;
                this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
                return false;
            }
            this.getNavigation().moveTo(path, BUILDINGBRIDGES_EMERGENCY_SHELTER_SPEED);
        }
        return true;
    }

    @Unique
    private void buildingbridges$tickBurrowSession() {
        if (this.buildingbridges$burrowBlock == null) {
            BlockPos candidate = CockroachGapNavigation.findBurrowBlock(this);
            if (candidate == null) {
                return;
            }

            Direction entryFace = CockroachGapNavigation.getEntryFace(candidate, this.position());
            boolean emergencyShelter = this.buildingbridges$isEmergencyContainerShelter();
            if (this.buildingbridges$hasContainerCampEntry(candidate, emergencyShelter)
                    && this.buildingbridges$canEnterContainerCamp(candidate)) {
                this.buildingbridges$startContainerCamp(candidate, emergencyShelter);
                return;
            }

            Direction exitFace = CockroachGapNavigation.getExitFace(this.level(), candidate, entryFace);
            if (exitFace == null) {
                return;
            }

            this.buildingbridges$burrowBlock = candidate;
            this.buildingbridges$burrowExitFace = exitFace;
            this.buildingbridges$burrowTicks = 0;
            this.buildingbridges$burrowY = this.getY();
            this.buildingbridges$climbSuppressTicks = BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS;
            this.buildingbridges$playBurrowSoundAndParticles(candidate);
            return;
        }

        this.buildingbridges$burrowTicks++;
        BlockState state = this.level().getBlockState(this.buildingbridges$burrowBlock);
        if (!CockroachGapNavigation.isCockroachBurrowBlock(this.level(), this.buildingbridges$burrowBlock)) {
            this.buildingbridges$ejectFromBurrow(true);
            return;
        }

        Vec3 exitTarget = CockroachGapNavigation.getExitTarget(this.buildingbridges$burrowBlock, this.buildingbridges$burrowExitFace);
        double horizontalExitDistance = this.position().multiply(1.0D, 0.0D, 1.0D)
                .distanceToSqr(exitTarget.multiply(1.0D, 0.0D, 1.0D));
        if (horizontalExitDistance < 0.16D || this.buildingbridges$burrowTicks >= BUILDINGBRIDGES_MAX_BURROW_TICKS) {
            this.buildingbridges$playBurrowSoundAndParticles(this.buildingbridges$burrowBlock, state);
            this.buildingbridges$ejectFromBurrow(false);
        }
    }

    @Unique
    private void buildingbridges$startContainerCamp(BlockPos pos) {
        this.buildingbridges$startContainerCamp(pos, false);
    }

    @Unique
    private void buildingbridges$startContainerCamp(BlockPos pos, boolean emergencyShelter) {
        // H7 (cockroach-behaviours plan §4.5): NoGravity must never reach
        // CockroachContainerReserve.store's NBT — force WALK before anything else, including the
        // reserve-store attempt itself.
        CockroachMovementState ms = (CockroachMovementState) (Object) this;
        ms.buildingbridges$forceWalk();
        if (this.level() instanceof ServerLevel serverLevel && CockroachContainerReserve.store(serverLevel, pos, this, emergencyShelter)) {
            this.discard();
            return;
        }
        this.buildingbridges$clearBurrow();
        this.buildingbridges$containerCampBlock = pos.immutable();
        this.buildingbridges$containerCampTicks = 0;
        this.buildingbridges$containerFoodSlot = this.buildingbridges$findContainerFoodSlot(pos, -1);
        this.buildingbridges$containerNoFoodTicks = 0;
        this.buildingbridges$containerMaintenanceTicks = 0;
        this.buildingbridges$containerCampEmergencyShelter = emergencyShelter;
        this.buildingbridges$containerEntryFace = CockroachGapNavigation.getEntryFace(pos, this.position());
        this.buildingbridges$lightShelterTarget = null;
        this.buildingbridges$containerCampY = this.getY();
        this.buildingbridges$containerCampWasInvisible = this.isInvisible();
        this.buildingbridges$containerCampWasNoAi = this.isNoAi();
        this.buildingbridges$containerCampWasNoPhysics = this.noPhysics;
        this.buildingbridges$climbSuppressTicks = BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS;
        this.getNavigation().stop();
        this.setInvisible(true);
        this.setNoAi(true);
        this.setPersistenceRequired();
        this.buildingbridges$snapToContainerCamp(pos);
        this.buildingbridges$playBurrowSoundAndParticles(pos);
    }

    @Unique
    private boolean buildingbridges$canEnterContainerCamp(BlockPos pos) {
        if (CockroachOothecaHelper.countContainerCockroaches(this.level(), pos) >= CockroachConfig.CONTAINER_MAX_POPULATION.get()) {
            return false;
        }
        // A cockroach that just exited/was released from this container is placed touching-adjacent
        // to it, so without this it re-passes every check below on its very next tick — instant
        // re-enter/eject loop with unthrottled sound+particles on both ends. This is the single
        // choke point all entry paths share (touched/nearby/light-shelter camp entry, burrow
        // session), so gating it here closes the loop everywhere at once.
        if (CockroachGapNavigation.isContainerReentryOnCooldown(this.level(), pos)) {
            return false;
        }
        long gameTime = this.level().getGameTime();
        String key = this.buildingbridges$containerEntryLockKey(pos);
        Long windowStartedAt = BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS.get(key);
        if (windowStartedAt == null
                || windowStartedAt + BUILDINGBRIDGES_CONTAINER_ENTRY_WINDOW_TICKS <= gameTime) {
            BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS.put(key, gameTime);
            BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS.put(key, 0);
            windowStartedAt = gameTime;
        }
        int attempts = BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS.getOrDefault(key, 0);
        if (attempts >= BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS_PER_WINDOW) {
            return false;
        }
        BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS.put(key, attempts + 1);
        if (BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS.size() > 512) {
            BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS.entrySet().removeIf(entry -> entry.getValue() + 200L < gameTime);
            BUILDINGBRIDGES_CONTAINER_ENTRY_ATTEMPTS.keySet().removeIf(entryKey -> !BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS.containsKey(entryKey));
        }
        return true;
    }

    @Unique
    private boolean buildingbridges$hasContainerCampEntry(BlockPos pos, boolean emergencyShelter) {
        return CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), pos)
                && this.level().getBlockState(pos.relative(CockroachGapNavigation.getEntryFace(pos, this.position()))).isAir();
    }

    @Unique
    private boolean buildingbridges$isEmergencyContainerShelter() {
        // Memoised: the RETURN-tick path asks this up to three times per tick (touched-camp entry,
        // emergency seek, burrow session) and each ask was a fresh 8-block Spider AABB query plus
        // the pheromone entity scan. Re-evaluated every BUILDINGBRIDGES_EMERGENCY_SHELTER_CACHE_TICKS.
        // A2: the MIN_VALUE != check is required — tickCount - Integer.MIN_VALUE overflows to a
        // negative number, which is always < the interval, so a never-yet-computed cache used to
        // return its Java-default `false` forever instead of ever actually computing.
        if (this.buildingbridges$emergencyShelterCacheTick != Integer.MIN_VALUE
                && this.tickCount - this.buildingbridges$emergencyShelterCacheTick
                < BUILDINGBRIDGES_EMERGENCY_SHELTER_CACHE_TICKS) {
            return this.buildingbridges$emergencyShelterCached;
        }
        this.buildingbridges$emergencyShelterCacheTick = this.tickCount;
        this.buildingbridges$emergencyShelterCached = CockroachGapNavigation.isEmergencyContainerShelter(this)
                || !this.level().getEntitiesOfClass(Spider.class, this.getBoundingBox().inflate(8.0D),
                spider -> spider.isAlive() && !spider.isSpectator()).isEmpty()
                // H4 (cockroach-behaviours plan §4.5): a hunted roach sprints for a container or bed,
                // same treatment as an 8-block Spider above.
                || CockroachThreats.isHuntingCatNearby(this, 8.0D);
        return this.buildingbridges$emergencyShelterCached;
    }

    /** Memoised isSafeOothecaSite for the cockroach's own block: re-evaluated when it moves to a
     *  new block or after BUILDINGBRIDGES_OOTHECA_SITE_RECHECK_TICKS, never every tick. */
    @Unique
    private boolean buildingbridges$isCurrentPosSafeOothecaSite(BlockPos current) {
        // A2: MIN_VALUE != guard — see buildingbridges$isEmergencyContainerShelter's javadoc for
        // why an un-guarded `tickCount - stamp < N` is unsafe against the MIN_VALUE sentinel.
        if (current.equals(this.buildingbridges$oothecaCheckedPos)
                && this.buildingbridges$oothecaCheckedPosTick != Integer.MIN_VALUE
                && this.tickCount - this.buildingbridges$oothecaCheckedPosTick
                < BUILDINGBRIDGES_OOTHECA_SITE_RECHECK_TICKS) {
            return this.buildingbridges$oothecaCheckedPosSafe;
        }
        boolean safe = buildingbridges$isSafeOothecaSite(this.level(), current);
        this.buildingbridges$oothecaCheckedPos = current.immutable();
        this.buildingbridges$oothecaCheckedPosSafe = safe;
        this.buildingbridges$oothecaCheckedPosTick = this.tickCount;
        return safe;
    }

    /** Memoised validity of the remembered ootheca target (null target is never valid). */
    @Unique
    private boolean buildingbridges$isOothecaTargetStillValid() {
        BlockPos target = this.buildingbridges$oothecaTarget;
        if (target == null) {
            return false;
        }
        // A2: this is the exact bug Astra flagged — without the MIN_VALUE != guard, a just-loaded
        // target (oothecaTargetValidTick reset to MIN_VALUE on load, see buildingbridges$loadContainerCamp)
        // had tickCount - MIN_VALUE overflow negative, permanently < the recheck interval, so a
        // loaded target was trusted forever and never actually re-validated.
        if (this.buildingbridges$oothecaTargetValidTick != Integer.MIN_VALUE
                && this.tickCount - this.buildingbridges$oothecaTargetValidTick
                < BUILDINGBRIDGES_OOTHECA_SITE_RECHECK_TICKS) {
            return true;
        }
        if (!buildingbridges$isSafeOothecaSite(this.level(), target)) {
            return false;
        }
        this.buildingbridges$oothecaTargetValidTick = this.tickCount;
        return true;
    }

    @Unique
    private String buildingbridges$containerEntryLockKey(BlockPos pos) {
        StringBuilder builder = new StringBuilder(this.level().dimension().location().toString());
        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(this.level(), pos)) {
            builder.append('|').append(containerPos.asLong());
        }
        return builder.toString();
    }

    @Unique
    private void buildingbridges$tickContainerCamp() {
        BlockPos campBlock = this.buildingbridges$containerCampBlock;
        if (campBlock == null) {
            return;
        }
        if (!CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), campBlock)) {
            this.buildingbridges$exitContainerCamp(true, false);
            return;
        }

        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);
        if (!this.isInvisible()) {
            this.setInvisible(true);
        }
        if (!this.isNoAi()) {
            this.setNoAi(true);
        }
        this.buildingbridges$climbSuppressTicks = BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS;
        this.buildingbridges$containerCampTicks++;

        int maintenanceInterval = this.buildingbridges$getContainerMaintenanceInterval(campBlock);
        if (this.buildingbridges$containerMaintenanceTicks++ < maintenanceInterval) {
            return;
        }

        this.buildingbridges$containerMaintenanceTicks = 0;
        this.getNavigation().stop();
        this.buildingbridges$snapToContainerCamp(campBlock);

        Container campContainer = CockroachGapNavigation.getCockroachStorageContainer(this.level(), campBlock);
        if (this.level() instanceof ServerLevel serverLevel && campContainer != null) {
            CockroachOothecaHelper.tickContainerOotheca(campContainer, serverLevel, campBlock, maintenanceInterval);
        }

        if (!this.buildingbridges$isContainerFoodSlotValid(campBlock, this.buildingbridges$containerFoodSlot)) {
            int nextSlot = this.buildingbridges$findContainerFoodSlot(campBlock, this.buildingbridges$containerFoodSlot);
            if (nextSlot >= 0) {
                this.buildingbridges$containerFoodSlot = nextSlot;
                this.buildingbridges$containerCampTicks = 0;
                this.buildingbridges$containerNoFoodTicks = 0;
                this.buildingbridges$containerCampEmergencyShelter = false;
            } else {
                if (this.buildingbridges$containerCampEmergencyShelter
                        && this.buildingbridges$shouldStayInEmergencyLightShelter(campBlock)) {
                    return;
                }
                this.buildingbridges$exitContainerCamp(false, false);
                return;
            }
        }

        if (this.buildingbridges$containerCampTicks >= CockroachConfig.containerFoodTicks()
                && this.buildingbridges$consumeContainerFood(campBlock, this.buildingbridges$containerFoodSlot)) {
            if (this.isBaby()) {
                this.setAge(0);
                this.buildingbridges$containerCampTicks = 0;
                this.buildingbridges$containerFoodSlot = this.buildingbridges$findContainerFoodSlot(campBlock, -1);
                if (this.buildingbridges$containerFoodSlot < 0
                        || this.random.nextDouble() < BUILDINGBRIDGES_CONTAINER_GROWN_EXIT_CHANCE) {
                    this.buildingbridges$exitContainerCamp(false, true);
                }
                return;
            }

            // Fix 1f: roll BEFORE exiting, exit, THEN queue — buildingbridges$clearContainerCamp
            // (called inside exitContainerCamp) never touches the queued-ootheca fields, so queuing
            // after it is safe. No more loose ootheca item dropped at the exit position: the roach
            // now walks to and lays on a canonical, validated site instead.
            boolean queueOotheca = this.random.nextDouble() < CockroachConfig.containerOothecaChance();
            this.buildingbridges$exitContainerCamp(false, true);
            if (queueOotheca) {
                this.buildingbridges$queueChestOothecaAfterExit(campBlock);
            }
            return;
        }
    }

    @Unique
    private boolean buildingbridges$tryPlaceContainerOotheca(BlockPos pos) {
        Container container = CockroachGapNavigation.getCockroachStorageContainer(this.level(), pos);
        if (!(this.level() instanceof ServerLevel serverLevel) || container == null) {
            return false;
        }
        return CockroachOothecaHelper.tryPlaceContainerOotheca(container, serverLevel, pos);
    }

    @Unique
    private void buildingbridges$queueChestOothecaAfterExit(BlockPos food) {
        this.buildingbridges$queuedChestOotheca = true;
        this.buildingbridges$oothecaTarget = this.buildingbridges$findSafeOothecaSiteNear(food);
        this.buildingbridges$oothecaTargetValidTick = this.tickCount;
        if (this.buildingbridges$oothecaTarget != null) {
            this.buildingbridges$resetOothecaProgress(this.buildingbridges$oothecaTarget);
        }
        this.buildingbridges$chestOothecaExitDelay = BUILDINGBRIDGES_CHEST_OOTHECA_EXIT_DELAY;
        this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
        // A7: setPersistenceRequired() removed — requiresCustomPersistence() already returns true
        // while buildingbridges$queuedChestOotheca is set, just above.
    }

    @Override
    public void buildingbridges$queueOothecaAfterContainerRelease(BlockPos food) {
        this.buildingbridges$queueChestOothecaAfterExit(food);
    }

    @Override
    public void buildingbridges$queueBredOotheca() {
        // Drop straight into the egg-ready window: seekSafeOothecaSite takes over next tick,
        // walks to a safe site and lets the timer run out there (AM's own tick drops the ootheca).
        this.timeUntilNextEgg = Math.min(this.timeUntilNextEgg, BUILDINGBRIDGES_EGG_READY_HOLD_TICKS);
    }

    @Unique
    private void buildingbridges$snapToContainerCamp(BlockPos pos) {
        this.noPhysics = true;
        this.setDeltaMovement(Vec3.ZERO);
        this.moveTo(pos.getX() + 0.5D, this.buildingbridges$containerCampY, pos.getZ() + 0.5D, this.getYRot(), this.getXRot());
        this.hurtMarked = true;
    }

    @Unique
    private boolean buildingbridges$consumeContainerFood(BlockPos pos, int slot) {
        Container container = CockroachGapNavigation.getCockroachStorageContainer(this.level(), pos);
        if (container == null) {
            return false;
        }

        if (slot < 0 || slot >= container.getContainerSize()) {
            return false;
        }

        ItemStack stack = container.getItem(slot);
        if (!CockroachContainerFoodHelper.isContainerFood(stack)) {
            return false;
        }
        stack.shrink(1);
        if (stack.isEmpty()) {
            container.setItem(slot, ItemStack.EMPTY);
        }
        container.setChanged();
        return true;
    }

    @Unique
    private boolean buildingbridges$isContainerFoodSlotValid(BlockPos pos, int slot) {
        Container container = CockroachGapNavigation.getCockroachStorageContainer(this.level(), pos);
        if (container == null || slot < 0 || slot >= container.getContainerSize()) {
            return false;
        }
        return CockroachContainerFoodHelper.isContainerFood(container.getItem(slot));
    }

    @Unique
    private int buildingbridges$getContainerMaintenanceInterval(BlockPos campBlock) {
        int interval = Math.max(1, CockroachConfig.CONTAINER_MAINTENANCE_INTERVAL.get());
        int campers = CockroachOothecaHelper.countContainerCockroaches(this.level(), campBlock);
        if (campers >= CockroachSwarmPressure.CONTAINER_FULLNESS_PRESSURE_THRESHOLD) {
            interval *= 2;
        }
        return Math.min(interval, 1200);
    }

    @Unique
    private int buildingbridges$findContainerFoodSlot(BlockPos pos, int excludedSlot) {
        Container container = CockroachGapNavigation.getCockroachStorageContainer(this.level(), pos);
        if (container == null) {
            return -1;
        }

        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (slot != excludedSlot && CockroachContainerFoodHelper.isContainerFood(container.getItem(slot))) {
                return slot;
            }
        }
        return -1;
    }

    @Unique
    private void buildingbridges$exitContainerCamp(boolean frantic, boolean voluntary) {
        if (this.buildingbridges$containerCampBlock == null) {
            this.buildingbridges$clearContainerCamp();
            return;
        }

        BlockPos campBlock = this.buildingbridges$containerCampBlock;
        Vec3 exitTarget = this.buildingbridges$getContainerExitTarget(campBlock);
        CockroachGapNavigation.markContainerExited(this.level(), campBlock);
        this.buildingbridges$clearContainerCamp();
        this.noPhysics = false;
        this.setNoAi(false);
        this.setInvisible(false);
        this.moveTo(exitTarget.x, exitTarget.y, exitTarget.z, this.getYRot(), this.getXRot());
        this.setDeltaMovement(
                (exitTarget.x - (campBlock.getX() + 0.5D)) * (frantic ? 0.35D : 0.12D),
                0.0D,
                (exitTarget.z - (campBlock.getZ() + 0.5D)) * (frantic ? 0.35D : 0.12D)
        );
        this.hurtMarked = true;
        this.buildingbridges$climbSuppressTicks = BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS;
        if (frantic || voluntary) {
            this.getNavigation().stop();
        }
        if (this.level().getBlockState(campBlock).isAir()) {
            this.buildingbridges$playBurrowSoundAndParticles(campBlock, Blocks.CHEST.defaultBlockState());
        } else {
            this.buildingbridges$playBurrowSoundAndParticles(campBlock);
        }
        this.refreshDimensions();
    }

    @Unique
    private Vec3 buildingbridges$getContainerExitTarget(BlockPos pos) {
        if (this.buildingbridges$containerEntryFace != null) {
            for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(this.level(), pos)) {
                Vec3 target = this.buildingbridges$getSafeContainerExitTarget(containerPos.relative(this.buildingbridges$containerEntryFace));
                if (target != null) {
                    return target;
                }
            }
        }

        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(this.level(), pos)) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                Vec3 target = this.buildingbridges$getSafeContainerExitTarget(containerPos.relative(direction));
                if (target != null) {
                    return target;
                }
            }
        }

        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(this.level(), pos)) {
            Vec3 target = this.buildingbridges$getSafeContainerExitTarget(containerPos.above());
            if (target != null) {
                return target;
            }
        }

        BlockPos fallback = pos.above();
        return new Vec3(fallback.getX() + 0.5D, fallback.getY(), fallback.getZ() + 0.5D);
    }

    @Unique
    private Vec3 buildingbridges$getSafeContainerExitTarget(BlockPos basePos) {
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos candidate = basePos.above(dy);
            Vec3 target = new Vec3(candidate.getX() + 0.5D, candidate.getY(), candidate.getZ() + 0.5D);
            if (this.buildingbridges$canOccupyContainerExit(target)) {
                return target;
            }
        }
        return null;
    }

    @Unique
    private boolean buildingbridges$canOccupyContainerExit(Vec3 target) {
        double halfWidth = Math.max(0.15D, this.getBbWidth() * 0.5D);
        AABB bounds = new AABB(
                target.x - halfWidth,
                target.y,
                target.z - halfWidth,
                target.x + halfWidth,
                target.y + Math.max(0.25D, this.getBbHeight()),
                target.z + halfWidth
        );
        return this.level().noCollision(this, bounds)
                && this.level().getFluidState(BlockPos.containing(target)).isEmpty();
    }

    @Unique
    private void buildingbridges$clearContainerCamp() {
        this.buildingbridges$containerCampBlock = null;
        this.buildingbridges$containerCampTicks = 0;
        this.buildingbridges$containerFoodSlot = -1;
        this.buildingbridges$containerNoFoodTicks = 0;
        this.buildingbridges$containerMaintenanceTicks = 0;
        this.buildingbridges$containerCampY = 0.0D;
        this.buildingbridges$containerEntryFace = null;
        this.buildingbridges$containerCampEmergencyShelter = false;
        this.setInvisible(this.buildingbridges$containerCampWasInvisible);
        this.setNoAi(this.buildingbridges$containerCampWasNoAi);
        this.noPhysics = this.buildingbridges$containerCampWasNoPhysics;
        this.buildingbridges$containerCampWasInvisible = false;
        this.buildingbridges$containerCampWasNoAi = false;
        this.buildingbridges$containerCampWasNoPhysics = false;
    }

    @Unique
    private void buildingbridges$ejectFromBurrow(boolean frantic) {
        if (this.buildingbridges$burrowBlock == null || this.buildingbridges$burrowExitFace == null) {
            this.buildingbridges$clearBurrow();
            return;
        }

        Vec3 exitTarget = CockroachGapNavigation.getExitTarget(this.buildingbridges$burrowBlock, this.buildingbridges$burrowExitFace);
        this.setPos(exitTarget.x, this.buildingbridges$burrowY, exitTarget.z);
        double strength = frantic ? 0.24D : 0.08D;
        double jitter = frantic ? 0.12D : 0.0D;
        this.setDeltaMovement(
                this.buildingbridges$burrowExitFace.getStepX() * strength + (this.random.nextDouble() - 0.5D) * jitter,
                0.0D,
                this.buildingbridges$burrowExitFace.getStepZ() * strength + (this.random.nextDouble() - 0.5D) * jitter
        );
        if (frantic) {
            this.getNavigation().stop();
        }
        this.buildingbridges$climbSuppressTicks = BUILDINGBRIDGES_CLIMB_SUPPRESS_TICKS;
        this.buildingbridges$clearBurrow();
    }

    @Unique
    private void buildingbridges$clearBurrow() {
        this.buildingbridges$burrowBlock = null;
        this.buildingbridges$burrowExitFace = null;
        this.buildingbridges$burrowTicks = 0;
        this.buildingbridges$burrowY = 0.0D;
    }

    @Unique
    private boolean buildingbridges$shouldUseVanillaCockroachLogic() {
        this.buildingbridges$refreshPressureCache();
        return this.buildingbridges$pressureCachedExiled;
    }

    @Unique
    private boolean buildingbridges$shouldUseSwarmRandomTickLogic() {
        this.buildingbridges$refreshPressureCache();
        return this.buildingbridges$pressureCachedSwarming;
    }

    @Unique
    private boolean buildingbridges$shouldRunSwarmCustomTick() {
        return (this.tickCount + this.getId() * 31) % BUILDINGBRIDGES_SWARM_CUSTOM_TICK_INTERVAL == 0;
    }

    @Unique
    private boolean buildingbridges$shouldRunExiledContainerEntryTick(int interval, int salt) {
        return Math.floorMod(this.tickCount + this.getId() * 31 + salt, interval) == 0;
    }

    @Unique
    private void buildingbridges$refreshPressureCache() {
        if (this.buildingbridges$pressureCacheTick == this.tickCount) {
            return;
        }
        this.buildingbridges$pressureCacheTick = this.tickCount;
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            this.buildingbridges$pressureCachedExiled = false;
            this.buildingbridges$pressureCachedSwarming = false;
            return;
        }
        this.buildingbridges$pressureCachedExiled = CockroachSwarmPressure.isExiled(serverLevel);
        this.buildingbridges$pressureCachedSwarming = !this.buildingbridges$pressureCachedExiled
                && CockroachSwarmPressure.isSwarming(serverLevel);
    }

    @Unique
    private void buildingbridges$clearCustomBehaviorMemory() {
        if (this.buildingbridges$lastCustomMemoryClearTick == this.tickCount) {
            return;
        }
        this.buildingbridges$lastCustomMemoryClearTick = this.tickCount;
        this.buildingbridges$oothecaTarget = null;
        this.buildingbridges$queuedChestOotheca = false;
        this.buildingbridges$chestOothecaExitDelay = 0;
        this.buildingbridges$lightShelterTarget = null;
        this.buildingbridges$lightShelterSearchCooldown = 0;
        if (this.buildingbridges$burrowBlock != null) {
            this.buildingbridges$ejectFromBurrow(true);
        } else {
            this.buildingbridges$clearBurrow();
        }
    }

    @Unique
    private void buildingbridges$playBurrowSoundAndParticles(BlockPos pos) {
        this.buildingbridges$playBurrowSoundAndParticles(pos, this.level().getBlockState(pos));
    }

    @Unique
    private void buildingbridges$playBurrowSoundAndParticles(BlockPos pos, BlockState state) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        serverLevel.playSound(null, pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS,
                state.getSoundType().getVolume() * 0.5F, state.getSoundType().getPitch() * 1.2F);
        serverLevel.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                14, 0.55D, 0.55D, 0.55D, 0.04D);
    }

    /** A6: ranked (best-score-first) candidates, capped at {@link
     *  #BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT} — the caller only ever probes that many for
     *  actual reachability, so the finder never needs to hand back more. */
    @Unique
    private List<BlockPos> buildingbridges$findSafeOothecaSiteCandidates() {
        BlockPos origin = this.blockPosition();
        List<BuildingBridgesOothecaCandidate> ranked = new ArrayList<>(BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT);

        for (BlockPos food : BlockPos.betweenClosed(origin.offset(-12, -4, -12), origin.offset(12, 4, 12))) {
            if (!CockroachOothecaHelper.isFoodSource(this.level(), food)) {
                continue;
            }

            for (BlockPos candidate : BlockPos.betweenClosed(food.offset(-3, -2, -3), food.offset(3, 2, 3))) {
                if (!buildingbridges$isSafeOothecaSite(this.level(), candidate)) {
                    continue;
                }

                int distanceToCockroach = (int) candidate.distSqr(origin);
                int distanceToFood = (int) candidate.distSqr(food);
                int darkness = CockroachConfig.OOTHECA_MAX_LIGHT.get() - buildingbridges$lightAt(this.level(), candidate);
                int shelter = CockroachOothecaHelper.shelterScore(this.level(), candidate);
                int stackBonus = CockroachOothecaHelper.canStackWorldOotheca(this.level(), candidate) ? 1000 : 0;
                int score = stackBonus + darkness * 8 + shelter * 6 - distanceToFood * 2 - distanceToCockroach;
                buildingbridges$insertRankedOothecaCandidate(ranked, candidate.immutable(), score);
            }
        }

        List<BlockPos> result = new ArrayList<>(ranked.size());
        for (BuildingBridgesOothecaCandidate scored : ranked) {
            result.add(scored.pos());
        }
        return result;
    }

    /** A6/#6: keeps {@code ranked} sorted descending by score and capped at {@link
     *  #BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT} entries — a simple bounded insertion sort, since
     *  the cap is tiny (4). #6: the same physical site can be rescanned once per nearby food block
     *  the outer loop visits (overlapping food searches) — dedupe by position, keeping only its
     *  highest score, BEFORE the cap can be reached, otherwise one popular site near several food
     *  blocks occupies every slot on its own and excludes other reachable sites entirely. */
    @Unique
    private static void buildingbridges$insertRankedOothecaCandidate(
            List<BuildingBridgesOothecaCandidate> ranked, BlockPos pos, int score) {
        for (int i = 0; i < ranked.size(); i++) {
            if (ranked.get(i).pos().equals(pos)) {
                if (score <= ranked.get(i).score()) {
                    // Already ranked at least as high under a different food block — nothing to do.
                    return;
                }
                ranked.remove(i);
                break;
            }
        }
        int insertAt = ranked.size();
        for (int i = 0; i < ranked.size(); i++) {
            if (score > ranked.get(i).score()) {
                insertAt = i;
                break;
            }
        }
        if (insertAt >= BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT) {
            return;
        }
        ranked.add(insertAt, new BuildingBridgesOothecaCandidate(pos, score));
        if (ranked.size() > BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT) {
            ranked.remove(ranked.size() - 1);
        }
    }

    private record BuildingBridgesOothecaCandidate(BlockPos pos, int score) {}

    /** A6: tries each ranked candidate's actual reachability (accuracy-0 {@code createPath} +
     *  {@code canReach()}), up to {@link #BUILDINGBRIDGES_OOTHECA_PATH_PROBE_LIMIT} probes, and
     *  returns the first reachable one — a best-scored site the roach cannot actually path to is
     *  worthless. */
    @Unique
    private BlockPos buildingbridges$findReachableSafeOothecaSite() {
        for (BlockPos candidate : buildingbridges$findSafeOothecaSiteCandidates()) {
            Path path = this.getNavigation().createPath(candidate, 0);
            if (path != null && path.canReach()) {
                return candidate;
            }
        }
        return null;
    }

    @Unique
    private BlockPos buildingbridges$findSafeOothecaSiteNear(BlockPos food) {
        BlockPos best = null;
        int bestScore = Integer.MIN_VALUE;

        for (BlockPos candidate : BlockPos.betweenClosed(food.offset(-4, -2, -4), food.offset(4, 2, 4))) {
            if (!buildingbridges$isSafeOothecaSite(this.level(), candidate)) {
                continue;
            }

            int distanceToFood = (int) candidate.distSqr(food);
            int darkness = CockroachConfig.OOTHECA_MAX_LIGHT.get() - buildingbridges$lightAt(this.level(), candidate);
            int shelter = CockroachOothecaHelper.shelterScore(this.level(), candidate);
            int stackBonus = CockroachOothecaHelper.canStackWorldOotheca(this.level(), candidate) ? 1000 : 0;
            int score = stackBonus + darkness * 8 + shelter * 6 - distanceToFood * 2;
            if (score > bestScore) {
                bestScore = score;
                best = candidate.immutable();
            }
        }

        return best;
    }

    /** A4: one-line delegate — {@link CockroachOothecaHelper#canLayOothecaAt} is now the ONE
     *  canonical predicate (environment + food + shelter + water), so the roach's own site search
     *  no longer duplicates any of that logic here. */
    @Unique
    private static boolean buildingbridges$isSafeOothecaSite(Level level, BlockPos pos) {
        return CockroachOothecaHelper.canLayOothecaAt(level, pos);
    }

    @Unique
    private static int buildingbridges$lightAt(Level level, BlockPos pos) {
        return Math.max(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
    }

    @Unique
    private static boolean buildingbridges$isScaredByLight(Level level, BlockPos pos) {
        return buildingbridges$lightAt(level, pos) > BUILDINGBRIDGES_LIGHT_SCARE_THRESHOLD;
    }

    @Unique
    private static boolean buildingbridges$isDarkLightShelter(Level level, BlockPos pos) {
        if (buildingbridges$lightAt(level, pos) >= BUILDINGBRIDGES_DARK_SHELTER_THRESHOLD) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }

        BlockState state = level.getBlockState(pos);
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        return state.getCollisionShape(level, pos).isEmpty()
                && above.getCollisionShape(level, pos.above()).isEmpty()
                && below.isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Unique
    private static String buildingbridges$lightShelterCacheKey(Level level, BlockPos pos) {
        return level.dimension().location()
                + ":" + (pos.getX() >> BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_CELL_SHIFT)
                + "," + (pos.getY() >> BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_CELL_SHIFT)
                + "," + (pos.getZ() >> BUILDINGBRIDGES_LIGHT_SHELTER_CACHE_CELL_SHIFT);
    }

}
