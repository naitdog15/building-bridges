package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachBurrowState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerCampState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerReserve;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachContainerFoodHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachGapNavigation;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachHeldState;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.LightShelterCache;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachOothecaHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachPheromoneHelper;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CockroachSwarmPressure;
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
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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

import java.util.HashMap;
import java.util.Map;

@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCockroach")
public abstract class AlexsMobsCockroachGapMixin extends Animal
        implements CockroachBurrowState, CockroachHeldState, CockroachContainerCampState {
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

    @Unique
    private static final int BUILDINGBRIDGES_OOTHECA_SEARCH_INTERVAL = 40;
    /** Longer cooldown after a FAILED ootheca-site search — avoids re-running the heavy nested
     *  block/water scan every 40 ticks for an egg-ready cockroach in a base with no valid site. */
    private static final int BUILDINGBRIDGES_OOTHECA_FAIL_INTERVAL = 200;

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

    @Inject(method = "<init>", at = @At("TAIL"), remap = false)
    private void buildingbridges$refreshSmallCockroachSize(EntityType<?> entityType, Level level, CallbackInfo ci) {
        this.goalSelector.addGoal(0, new AvoidEntityGoal<>(this, Spider.class, 10.0F, 1.35D, 1.55D));
        this.goalSelector.addGoal(0, new AvoidEntityGoal<>(this, Player.class,
                CockroachPheromoneHelper::hasBugPheromones,
                8.0F, 1.45D, 1.65D,
                entity -> entity instanceof Player player && !player.isCreative() && !player.isSpectator()));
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

    @Inject(method = "m_8119_", at = @At("HEAD"), remap = false)
    private void buildingbridges$seekSafeOothecaSite(CallbackInfo ci) {
        if (this.level().isClientSide || this.buildingbridges$burrowBlock != null || this.buildingbridges$isHeldBySpider()
                || !this.isAlive() || this.isBaby()
                || this.timeUntilNextEgg > BUILDINGBRIDGES_EGG_READY_HOLD_TICKS) {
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
            this.buildingbridges$oothecaTarget = buildingbridges$findSafeOothecaSite();
            // Freshly found sites were just validated inside the search — don't re-scan next tick.
            this.buildingbridges$oothecaTargetValidTick = this.tickCount;
            if (this.buildingbridges$oothecaTarget == null) {
                // Failed search — a dry/dark base with no water-adjacent site triggers the
                // heaviest path (the full radius^3 water scan on every otherwise-valid candidate).
                // Back off hard so we don't repeat that whole nested scan every 40 ticks; an
                // egg-ready cockroach with nowhere to lay simply waits longer between attempts.
                // Site selection is unchanged — when a valid site exists it is still found.
                this.buildingbridges$oothecaSearchCooldown = BUILDINGBRIDGES_OOTHECA_FAIL_INTERVAL;
            }
        }

        if (this.buildingbridges$oothecaTarget != null) {
            this.getNavigation().moveTo(
                    this.buildingbridges$oothecaTarget.getX() + 0.5D,
                    this.buildingbridges$oothecaTarget.getY(),
                    this.buildingbridges$oothecaTarget.getZ() + 0.5D,
                    1.0D
            );
        }
        this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
    }

    @Inject(method = "m_7378_", at = @At("TAIL"), remap = false)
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

    @Inject(method = "m_7380_", at = @At("TAIL"), remap = false)
    private void buildingbridges$loadContainerCamp(CompoundTag tag, CallbackInfo ci) {
        this.buildingbridges$queuedChestOotheca = tag.getBoolean("BuildingBridgesQueuedChestOotheca");
        this.buildingbridges$chestOothecaExitDelay = tag.getInt("BuildingBridgesChestOothecaExitDelay");
        if (tag.getBoolean("BuildingBridgesHasOothecaTarget")) {
            this.buildingbridges$oothecaTarget = new BlockPos(
                    tag.getInt("BuildingBridgesOothecaTargetX"),
                    tag.getInt("BuildingBridgesOothecaTargetY"),
                    tag.getInt("BuildingBridgesOothecaTargetZ")
            );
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

    @Inject(method = "m_8119_", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$tickContainerCampOnly(CallbackInfo ci) {
        if (this.buildingbridges$containerCampBlock == null) {
            return;
        }

        this.buildingbridges$tickContainerCamp();
        ci.cancel();
    }

    @Inject(method = "m_8119_", at = @At("RETURN"), remap = false)
    private void buildingbridges$assistHorizontalGapPassage(CallbackInfo ci) {
        if (this.level().isClientSide || this.buildingbridges$isHeldBySpider() || !this.isAlive()) {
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
        if (this.buildingbridges$tryEnterTouchedContainerCamp(false)) {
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
                || this.isDancing() || !buildingbridges$isScaredByLight(this.level(), this.blockPosition())) {
            this.buildingbridges$lightShelterTarget = null;
            return false;
        }

        if (this.buildingbridges$lightShelterSearchCooldown > 0) {
            this.buildingbridges$lightShelterSearchCooldown--;
        }

        if (this.buildingbridges$lightShelterTarget == null
                || !this.buildingbridges$isUsableLightShelter(this.buildingbridges$lightShelterTarget)) {
            if (this.buildingbridges$lightShelterSearchCooldown > 0) {
                this.buildingbridges$franticLightJitter();
                return true;
            }
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            this.buildingbridges$lightShelterTarget = this.buildingbridges$findLightShelter();
        }

        if (this.buildingbridges$lightShelterTarget == null) {
            this.buildingbridges$franticLightJitter();
            return true;
        }

        if (this.buildingbridges$tryEnterLightShelterContainer(this.buildingbridges$lightShelterTarget)) {
            this.buildingbridges$lightShelterTarget = null;
            return true;
        }

        int repathInterval = this.buildingbridges$shouldUseSwarmRandomTickLogic()
                ? BUILDINGBRIDGES_SWARM_REPATH_INTERVAL
                : BUILDINGBRIDGES_LIGHT_SHELTER_REPATH_INTERVAL;
        if (this.tickCount % repathInterval == 0 || this.getNavigation().isDone()) {
            this.getNavigation().moveTo(
                    this.buildingbridges$lightShelterTarget.getX() + 0.5D,
                    this.buildingbridges$lightShelterTarget.getY(),
                    this.buildingbridges$lightShelterTarget.getZ() + 0.5D,
                    1.65D
            );
        }
        this.buildingbridges$franticLightJitter();
        return true;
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
            }

            if (!buildingbridges$isDarkLightShelter(this.level(), candidate)) {
                continue;
            }

            int darkness = BUILDINGBRIDGES_DARK_SHELTER_THRESHOLD - buildingbridges$lightAt(this.level(), candidate);
            int shelter = buildingbridges$shelterScore(this.level(), candidate);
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
                || buildingbridges$isDarkLightShelter(this.level(), pos);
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
            if (!CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), candidate)
                    || !this.buildingbridges$hasContainerCampEntry(candidate, true)
                    || CockroachOothecaHelper.countContainerCockroaches(this.level(), candidate)
                    >= CockroachConfig.CONTAINER_MAX_POPULATION.get()) {
                continue;
            }
            int score = 1000 - (int) candidate.distSqr(origin)
                    - buildingbridges$lightAt(this.level(), candidate) * 4;
            if (score > bestScore) {
                bestScore = score;
                best = candidate.immutable();
            }
        }
        return best;
    }

    @Unique
    private boolean buildingbridges$tryEnterLightShelterContainer(BlockPos pos) {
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

    @Unique
    private void buildingbridges$franticLightJitter() {
        Vec3 motion = this.getDeltaMovement();
        double angle = this.random.nextDouble() * Math.PI * 2.0D;
        Vec3 push = new Vec3(Math.cos(angle) * 0.035D, 0.0D, Math.sin(angle) * 0.035D);
        this.setDeltaMovement(motion.x + push.x, motion.y, motion.z + push.z);
        this.hurtMarked = true;
    }

    @Inject(method = "m_7023_", at = @At("HEAD"), remap = false)
    private void buildingbridges$enableBurrowCollision(Vec3 travelVector, CallbackInfo ci) {
        this.buildingbridges$wasNoPhysics = this.noPhysics;
        if (this.buildingbridges$burrowBlock != null || this.buildingbridges$containerCampBlock != null) {
            this.noPhysics = true;
        }
    }

    @Inject(method = "m_7023_", at = @At("RETURN"), remap = false)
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
        if (this.buildingbridges$lightShelterTarget == null
                || !CockroachGapNavigation.isCockroachStorageContainerBlock(this.level(), this.buildingbridges$lightShelterTarget)) {
            if (this.buildingbridges$lightShelterSearchCooldown > 0) {
                return false;
            }
            this.buildingbridges$lightShelterSearchCooldown = BUILDINGBRIDGES_LIGHT_SHELTER_SEARCH_INTERVAL;
            this.buildingbridges$lightShelterTarget = this.buildingbridges$findEmergencyContainerShelter();
        }
        if (this.buildingbridges$lightShelterTarget == null) {
            return false;
        }
        if (this.buildingbridges$tryEnterLightShelterContainer(this.buildingbridges$lightShelterTarget)) {
            this.buildingbridges$lightShelterTarget = null;
            return true;
        }
        int repathInterval = this.buildingbridges$shouldUseSwarmRandomTickLogic()
                ? BUILDINGBRIDGES_SWARM_REPATH_INTERVAL
                : BUILDINGBRIDGES_LIGHT_SHELTER_REPATH_INTERVAL;
        if (this.tickCount % repathInterval == 0 || this.getNavigation().isDone()) {
            this.getNavigation().moveTo(
                    this.buildingbridges$lightShelterTarget.getX() + 0.5D,
                    this.buildingbridges$lightShelterTarget.getY(),
                    this.buildingbridges$lightShelterTarget.getZ() + 0.5D,
                    1.65D
            );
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
        if (this.tickCount - this.buildingbridges$emergencyShelterCacheTick
                < BUILDINGBRIDGES_EMERGENCY_SHELTER_CACHE_TICKS) {
            return this.buildingbridges$emergencyShelterCached;
        }
        this.buildingbridges$emergencyShelterCacheTick = this.tickCount;
        this.buildingbridges$emergencyShelterCached = CockroachGapNavigation.isEmergencyContainerShelter(this)
                || !this.level().getEntitiesOfClass(Spider.class, this.getBoundingBox().inflate(8.0D),
                spider -> spider.isAlive() && !spider.isSpectator()).isEmpty();
        return this.buildingbridges$emergencyShelterCached;
    }

    /** Memoised isSafeOothecaSite for the cockroach's own block: re-evaluated when it moves to a
     *  new block or after BUILDINGBRIDGES_OOTHECA_SITE_RECHECK_TICKS, never every tick. */
    @Unique
    private boolean buildingbridges$isCurrentPosSafeOothecaSite(BlockPos current) {
        if (current.equals(this.buildingbridges$oothecaCheckedPos)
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
        if (this.tickCount - this.buildingbridges$oothecaTargetValidTick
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

            if (this.level() instanceof ServerLevel serverLevel
                    && this.random.nextDouble() < CockroachConfig.containerOothecaChance()) {
                Vec3 dropPos = this.buildingbridges$getContainerExitTarget(campBlock);
                CockroachOothecaHelper.spawnDroppedOotheca(serverLevel, dropPos == null ? this.position() : dropPos);
            }
            this.buildingbridges$exitContainerCamp(false, true);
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
        this.buildingbridges$chestOothecaExitDelay = BUILDINGBRIDGES_CHEST_OOTHECA_EXIT_DELAY;
        this.timeUntilNextEgg = BUILDINGBRIDGES_EGG_READY_HOLD_TICKS;
        this.setPersistenceRequired();
    }

    @Override
    public void buildingbridges$queueOothecaAfterContainerRelease(BlockPos food) {
        this.buildingbridges$queueChestOothecaAfterExit(food);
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

    @Unique
    private BlockPos buildingbridges$findSafeOothecaSite() {
        BlockPos origin = this.blockPosition();
        BlockPos best = null;
        int bestScore = Integer.MIN_VALUE;

        for (BlockPos food : BlockPos.betweenClosed(origin.offset(-12, -4, -12), origin.offset(12, 4, 12))) {
            if (!buildingbridges$isFoodSource(this.level(), food)) {
                continue;
            }

            for (BlockPos candidate : BlockPos.betweenClosed(food.offset(-3, -2, -3), food.offset(3, 2, 3))) {
                if (!buildingbridges$isSafeOothecaSite(this.level(), candidate)) {
                    continue;
                }

                int distanceToCockroach = (int) candidate.distSqr(origin);
                int distanceToFood = (int) candidate.distSqr(food);
                int darkness = CockroachConfig.OOTHECA_MAX_LIGHT.get() - buildingbridges$lightAt(this.level(), candidate);
                int shelter = buildingbridges$shelterScore(this.level(), candidate);
                int stackBonus = CockroachOothecaHelper.canStackWorldOotheca(this.level(), candidate) ? 1000 : 0;
                int score = stackBonus + darkness * 8 + shelter * 6 - distanceToFood * 2 - distanceToCockroach;
                if (score > bestScore) {
                    bestScore = score;
                    best = candidate.immutable();
                }
            }
        }

        return best;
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
            int shelter = buildingbridges$shelterScore(this.level(), candidate);
            int stackBonus = CockroachOothecaHelper.canStackWorldOotheca(this.level(), candidate) ? 1000 : 0;
            int score = stackBonus + darkness * 8 + shelter * 6 - distanceToFood * 2;
            if (score > bestScore) {
                bestScore = score;
                best = candidate.immutable();
            }
        }

        return best;
    }

    @Unique
    private static boolean buildingbridges$isSafeOothecaSite(Level level, BlockPos pos) {
        if (buildingbridges$lightAt(level, pos) > CockroachConfig.OOTHECA_MAX_LIGHT.get() || level.canSeeSky(pos)) {
            return false;
        }
        if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }

        // Cheap geometric + food + shelter validity FIRST. The water-proximity scan
        // (buildingbridges$hasWaterNearOothecaSite) is a radius^3 fluid scan — up to ~390k
        // cells at the default radius — so it MUST run last, only for sites that already
        // passed every cheaper gate. Reordering is behaviour-exact (same boolean result):
        // a site is valid iff it is dark, dry, geometrically sound, near food, sheltered,
        // AND near water — order of the && terms does not change the outcome, only cost.
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        boolean siteOk;
        if (CockroachOothecaHelper.canStackWorldOotheca(level, pos)) {
            siteOk = above.getCollisionShape(level, pos.above()).isEmpty()
                    && below.isFaceSturdy(level, pos.below(), Direction.UP)
                    && buildingbridges$hasNearbyFood(level, pos)
                    && buildingbridges$shelterScore(level, pos) >= 2;
        } else {
            BlockState state = level.getBlockState(pos);
            siteOk = state.getCollisionShape(level, pos).isEmpty()
                    && state.isAir()
                    && above.getCollisionShape(level, pos.above()).isEmpty()
                    && below.isFaceSturdy(level, pos.below(), Direction.UP)
                    && buildingbridges$hasNearbyFood(level, pos)
                    && buildingbridges$shelterScore(level, pos) >= 2;
        }
        if (!siteOk) {
            return false;
        }
        // Expensive water-proximity scan LAST.
        return buildingbridges$hasWaterNearOothecaSite(level, pos);
    }

    @Unique
    private static boolean buildingbridges$hasWaterNearOothecaSite(Level level, BlockPos pos) {
        int radius = CockroachConfig.OOTHECA_WATER_RADIUS.get();
        for (BlockPos check : BlockPos.betweenClosed(pos.offset(-radius, -radius, -radius), pos.offset(radius, radius, radius))) {
            if (check.distSqr(pos) <= radius * radius
                    && level.getFluidState(check).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private static boolean buildingbridges$hasNearbyFood(Level level, BlockPos pos) {
        for (BlockPos check : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 2, 4))) {
            if (buildingbridges$isFoodSource(level, check)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private static boolean buildingbridges$isFoodSource(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof CropBlock
                || state.getBlock() instanceof CocoaBlock
                || state.getBlock() instanceof SugarCaneBlock
                || state.is(Blocks.SPAWNER)) {
            return true;
        }

        Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
        if (container == null) {
            return false;
        }

        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (CockroachContainerFoodHelper.isContainerFood(container.getItem(slot))) {
                return true;
            }
        }
        return false;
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

    @Unique
    private static int buildingbridges$shelterScore(Level level, BlockPos pos) {
        int score = level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty() ? 0 : 2;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(direction);
            if (!level.getBlockState(side).getCollisionShape(level, side).isEmpty()) {
                score++;
            }
        }
        return score;
    }
}
