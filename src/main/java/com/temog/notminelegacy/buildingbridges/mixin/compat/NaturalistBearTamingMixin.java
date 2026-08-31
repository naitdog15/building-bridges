package com.temog.notminelegacy.buildingbridges.mixin.compat;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearReturnHomeGoal;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDevourHoneyGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFollowWhenHoneyed;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearHoneyApproachGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearTetherGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFoodRaidTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearHoneyAggroTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearWanderPreyTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearThreatTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearGuardCubGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearTamedCubGuardGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearArmedRaiderReactGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearHoneyInterestGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearGroundFoodGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFishHuntGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFloatGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.Mob;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDefendOwnerGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearOwnerHurtTargetGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearProtectCubGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearCubFollowParentGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFollowCubGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearStandoffGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearBeehiveRaidGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearFleeBeeGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearRiderGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearSitGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearCubReactionGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearReturnToDenGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearCubDenWanderGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearDenDefenseGoal;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.NaturalistBearSeekShoreGoal;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.worldgen.BearDenFeature;
import net.minecraft.util.Mth;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.UUID;

/**
 * Grafts taming, riding, sitting, and temper behaviour onto Naturalist Bear.
 *
 * Taming: player THROWS (Q) a honey item → bear eats it → 1-in-3 chance to tame.
 * Hand-feeding honey no longer tames; it only triggers the honey overlay.
 *
 * Temper (1–5, synced): persisted per entity, derived from UUID if not loaded from NBT.
 *   1 = gentle/Winnie-the-Pooh, 5 = permanently enraged.
 * Modifiers: honey eaten → temper−1; player nearby with weapon → temper+1 (every 60 ticks);
 *   nearby adult bear kills a cub → lockTemper() (temper locked at 5 forever).
 *
 * Six new EntityDataAccessors are registered at Bear class-load time via a {@code <clinit>}
 * injection so their IDs follow Bear's own fields without conflict.
 */
@Mixin(targets = "com.starfish_studios.naturalist.common.entity.Bear")
public abstract class NaturalistBearTamingMixin extends Animal implements IBearTameCompanion {

    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_TAME;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$ORDERED_SIT;
    @Unique private static EntityDataAccessor<Optional<UUID>> buildingbridges$OWNER;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_HONEYED;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_GRABBING;
    @Unique private static EntityDataAccessor<Integer>        buildingbridges$TEMPER;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$TEMPER_LOCKED;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_BERRIED;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_STEER_COOP;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_RAIDING;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_STANDOFF;
    @Unique private static EntityDataAccessor<Boolean>        buildingbridges$IS_SHAKING;
    /** Cached ResourceLocation for this entity type — avoids per-tick allocation in aiStep. */
    @Unique private static ResourceLocation buildingbridges$BEAR_RL;


    @Unique private int   buildingbridges$steerCoopTicks;
    @Unique private int   buildingbridges$steerStubTicks;
    @Unique private int   buildingbridges$honeyedTicks;
    /** Nearest-player cache refreshed every 10 ticks at range 20. All aiStep scans read this
     *  instead of calling getNearestPlayer individually. Range-gated callers do a distanceToSqr
     *  check against their own radius after reading from the cache. */
    @Unique private Player buildingbridges$nearestPlayerCache;
    @Unique private int   buildingbridges$berriedTicks;
    @Unique private int   buildingbridges$cubProtectTicks;
    @Unique private int   buildingbridges$grabAnimTicks;
    /** True while a FeedCubGoal is carrying foraged food to a cub — suppresses the force-eat. */
    @Unique private boolean buildingbridges$feedingCub;
    /** True while the fish-hunt goal is swimming for / carrying a catch — suppresses the force-eat. */
    @Unique private boolean buildingbridges$fishHunting;
    /**
     * Stashes the carried catch across native {@code Bear.hurt()} so the native spit-on-hurt
     * drop is skipped while fish-hunting. Empty except for the duration of a single hurt() call.
     */
    @Unique private ItemStack buildingbridges$spitGuard = ItemStack.EMPTY;
    /** True while the fish-hunt goal is diving DOWN — read by NaturalistBearFloatGoal to stop floating. */
    @Unique private boolean buildingbridges$diving;
    /** True during APPROACH phase — FloatGoal reads this to allow surface float in open water. */
    @Unique private boolean buildingbridges$approachingFish;
    /** Ticks remaining where incoming damage is still capped at 1 heart after a standoff ends. */
    @Unique private int buildingbridges$postStandoffProtectionTicks = 0;

    /**
     * Territorial dominance flag. True when this bear has won its most recent standoff.
     * Two bears with matching dominance engage at normal rate; mismatched pairs are blocked
     * (dominant won't initiate against non-dominant; non-dominant has a rare underdog chance).
     */
    @Unique private boolean buildingbridges$dominant = false;
    /** Water swimming nav/control (lazy) swapped in while the bear hunts fish in water. */
    @Unique private WaterBoundPathNavigation   buildingbridges$waterNav;
    @Unique private SmoothSwimmingMoveControl  buildingbridges$swimControl;
    @Unique private PathNavigation             buildingbridges$groundNav;
    @Unique private MoveControl                buildingbridges$groundControl;
    @Unique private boolean                    buildingbridges$swimModeActive;
    @Unique private float buildingbridges$boldness = -1f;
    /** Tracks the last owner-inflicted hurt timestamp so we only raise temper once per hit. */
    @Unique private int   buildingbridges$lastOwnerHurtProcessed = -1;
    /** Ticks remaining before prey-targeting goals are allowed again. Set on prey kill. */
    @Unique private int   buildingbridges$huntCooldownTicks;
    /** Last getLastHurtMobTimestamp() value we processed for prey-kill detection. */
    @Unique private int   buildingbridges$lastPreyKillTs = -1;

    // Enraged (5, locked) grief timer: counts down 72000 ticks (3 in-game days) then auto-unlocks.
    // Any cub death resets this via lockTemper(). No honey tribute involved.
    @Unique private int buildingbridges$griefTicks;
    // Aggressive (4) tribute system: bears at level 4 require a random threshold (6–10) of
    // honey/berry items eaten before they can soften to level 3. Rolled on entering level 4.
    @Unique private int buildingbridges$griefSoothes;   // honey/berries eaten toward the threshold
    @Unique private int buildingbridges$griefThreshold; // random target (6–10), 0 = not yet rolled
    // Wild-honey flag: set by BeehiveRaidGoal after a hive is raided. DevourHoneyGoal checks
    // this before attempting tame — if >0, the honey came from a hive, not a player drop.
    // Counts down 200 ticks as a safety expiry in case the bear never eats the honey.
    @Unique private int buildingbridges$wildHoneyPendingTicks;
    // Standoff opponent — the specific bear this instance is paired with in a 1v1 territorial
    // standoff. Not synced; server-only. Drives the per-tick proximity check that sets IS_STANDOFF.
    // Null when not in a standoff. Set/cleared by NaturalistBearStandoffGoal via setStandoffOpponent().
    @Unique private com.starfish_studios.naturalist.common.entity.Bear buildingbridges$standoffOpponent = null;
    // Mounted-attack cooldown: set to 20 ticks when performMountedAttack() fires.
    // Prevents rapid LMB spam from triggering the swipe + animation every packet.
    @Unique private int buildingbridges$mountedAttackCooldown;
    // Shear cooldown: 6000 ticks (5 min) between fur harvests.
    @Unique private int buildingbridges$shearCooldown;
    // Forage break-off window: while > 0 the bear has dropped combat to eat nearby honey/food,
    // and the on-sight aggro goals stand down so it can reach the item. Opened at a very low
    // per-second chance in tickTimers; counts down to 0.
    @Unique private int buildingbridges$forageBreakoffTicks;
    // Sleep wake lock: set when the bear (or a nearby cub) is struck. While > 0 the sleep goal is
    // forced to release so a napping bear actually wakes on a hit. Counts down in tickTimers.
    @Unique private int buildingbridges$wakeLockTicks;

    /** Den position — only set when the bear has an ACTUAL cave den structure. null for roamers/tamed. */
    @Unique private BlockPos buildingbridges$denPos = null;
    /**
     * Territory home anchor — always set for any bear that has been anchored, whether it has a real
     * cave den or not.  Roamers get their spawn position; tamed bears keep the position they held
     * when tamed.  Drives restrictTo and ReturnHomeGoal regardless of den status.
     * Saved separately to NBT so it survives reloads even when denPos is null.
     */
    @Unique private BlockPos buildingbridges$homePos = null;
    /** Set in finalizeSpawn; cleared on first aiStep so the scan runs outside worldgen context. */
    @Unique private boolean buildingbridges$needsDenScan = false;
    /**
     * Whether the den hierarchy is allowed to DISCARD this bear when no cave is found.
     * Only true for genuinely new NATURAL/CHUNK_GENERATION spawns. Command / spawn-egg / bred /
     * summoned bears and pre-existing loaded bears never get discarded — they become roamers.
     */
    @Unique private boolean buildingbridges$denCanDiscard = false;
    /** Set by resolveDenHome — true when the returned BlockPos is a real cave den marker. */
    @Unique private boolean buildingbridges$lastResolveWasDen = false;

    /** Consecutive ticks the bear has been stuck in a cobweb (drives the break-through chance). */
    @Unique private int buildingbridges$webStuckTicks = 0;
    /** tickCount of the last tick the bear was in a cobweb — used to detect leaving / re-entering. */
    @Unique private int buildingbridges$lastWebTick = -10;
    // HOME_RADIUS and ABANDON_DIST_SQ are now read from BearConfig at use-sites.

    // Post-water body-shake state (mirrors vanilla Wolf).
    // wasInWater stays true from the moment the bear enters water until the shake completes,
    // so the trigger fires reliably as soon as the bear stops pathfinding on solid ground.
    @Unique private boolean buildingbridges$wasInWater;
    // Per-tick animation counter for server-side particle timing.  NOT synced — the client
    // model mixin drives its own frame-accurate counter from IS_SHAKING + tickCount.
    @Unique private float   buildingbridges$shakeAnimSrv;
    @Unique private float   buildingbridges$shakeAnimOSrv;

    protected NaturalistBearTamingMixin(EntityType<? extends Animal> type, Level level) {
        super(type, level);
    }

    // ================================================================
    //  1. Register accessor IDs at Bear class-load
    // ================================================================

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void buildingbridges$registerAccessors(CallbackInfo ci) {
        var bear = com.starfish_studios.naturalist.common.entity.Bear.class;
        buildingbridges$IS_TAME       = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$ORDERED_SIT   = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$OWNER         = SynchedEntityData.defineId(bear, EntityDataSerializers.OPTIONAL_UUID);
        buildingbridges$IS_HONEYED    = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_GRABBING   = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$TEMPER        = SynchedEntityData.defineId(bear, EntityDataSerializers.INT);
        buildingbridges$TEMPER_LOCKED = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_BERRIED    = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_STEER_COOP = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_RAIDING    = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_STANDOFF   = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$IS_SHAKING    = SynchedEntityData.defineId(bear, EntityDataSerializers.BOOLEAN);
        buildingbridges$BEAR_RL       = new ResourceLocation("naturalist", "bear");
        LogUtils.getLogger().info("[BuildingBridges] Naturalist Bear taming mixin initialised");
    }

    // ================================================================
    //  2. Default values per-instance
    // ================================================================

    @Inject(method = "defineSynchedData", at = @At("TAIL"), remap = false)
    private void buildingbridges$defineData(CallbackInfo ci) {
        this.entityData.define(buildingbridges$IS_TAME,       false);
        this.entityData.define(buildingbridges$ORDERED_SIT,   false);
        this.entityData.define(buildingbridges$OWNER,         Optional.empty());
        this.entityData.define(buildingbridges$IS_HONEYED,    false);
        this.entityData.define(buildingbridges$IS_GRABBING,   false);
        this.entityData.define(buildingbridges$TEMPER,        0); // 0 = not yet initialised
        this.entityData.define(buildingbridges$TEMPER_LOCKED, false);
        this.entityData.define(buildingbridges$IS_BERRIED,    false);
        this.entityData.define(buildingbridges$IS_STEER_COOP, false);
        this.entityData.define(buildingbridges$IS_RAIDING,    false);
        this.entityData.define(buildingbridges$IS_STANDOFF,   false);
        this.entityData.define(buildingbridges$IS_SHAKING,    false);
    }

    // ================================================================
    //  3. NBT persistence
    // ================================================================

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void buildingbridges$readNbt(CompoundTag tag, CallbackInfo ci) {
        if (tag.hasUUID("BB_BearOwner")) {
            this.entityData.set(buildingbridges$OWNER, Optional.of(tag.getUUID("BB_BearOwner")));
            this.entityData.set(buildingbridges$IS_TAME, true);
        } else {
            this.entityData.set(buildingbridges$OWNER, Optional.empty());
            this.entityData.set(buildingbridges$IS_TAME, false);
        }
        this.entityData.set(buildingbridges$ORDERED_SIT, tag.getBoolean("BB_BearSit"));
        int savedTemper = tag.getInt("BB_BearTemper");
        if (savedTemper >= 1 && savedTemper <= 5) {
            this.entityData.set(buildingbridges$TEMPER, savedTemper);
        }
        this.entityData.set(buildingbridges$TEMPER_LOCKED, tag.getBoolean("BB_BearTemperLocked"));
        buildingbridges$griefTicks     = tag.getInt("BB_BearGriefTicks");
        buildingbridges$griefSoothes   = tag.getInt("BB_BearGriefSoothes");
        buildingbridges$griefThreshold = tag.getInt("BB_BearGriefThreshold");
        // Restore the honey-overlay window so it survives chunk reloads / relogs.
        // Without this, IS_HONEYED (synced, never auto-saved) and honeyedTicks
        // (transient) both reset, dropping the overlay mid-window.
        int savedHoneyed = tag.getInt("BB_BearHoneyedTicks");
        if (savedHoneyed > 0) {
            buildingbridges$honeyedTicks = savedHoneyed;
            this.entityData.set(buildingbridges$IS_HONEYED, true);
        }
        int savedBerried = tag.getInt("BB_BearBerriedTicks");
        if (savedBerried > 0) {
            buildingbridges$berriedTicks = savedBerried;
            this.entityData.set(buildingbridges$IS_BERRIED, true);
        }
        // Restore the carry-to-cub suppression so a save mid-carry doesn't let the force-eat
        // immediately swallow the cub's food on the first post-load tick. GroundFoodGoal's canUse
        // detects the orphaned carry (flag set, not actively delivering) and drops the food back.
        buildingbridges$feedingCub = tag.getBoolean("BB_BearFeedingCub");
        // Restore real cave den (only present for actual den-owning wild bears).
        if (tag.contains("BB_BearDenX")) {
            buildingbridges$denPos = new BlockPos(
                tag.getInt("BB_BearDenX"),
                tag.getInt("BB_BearDenY"),
                tag.getInt("BB_BearDenZ"));
        }
        // Restore territory home anchor (roamers, tamed, and den bears all write this key).
        if (tag.contains("BB_BearHomeX")) {
            buildingbridges$homePos = new BlockPos(
                tag.getInt("BB_BearHomeX"),
                tag.getInt("BB_BearHomeY"),
                tag.getInt("BB_BearHomeZ"));
        } else if (buildingbridges$denPos != null) {
            // Migration: old save has denPos but no homePos — treat denPos as home.
            buildingbridges$homePos = buildingbridges$denPos;
        }
        // Re-apply restrictTo from homePos (vanilla never saves restriction state to NBT).
        if (buildingbridges$homePos != null) {
            int radius = this.isBaby() ? 20 : BearConfig.HOME_RADIUS.get();
            this.restrictTo(buildingbridges$homePos, radius);
        } else if (!this.entityData.get(buildingbridges$IS_TAME) && !this.isBaby()) {
            // Legacy bear with no saved home (pre-dates this feature) — scan on next tick.
            buildingbridges$needsDenScan = true;
        }
        buildingbridges$dominant = tag.getBoolean("BB_BearDominance");
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"), remap = false)
    private void buildingbridges$writeNbt(CompoundTag tag, CallbackInfo ci) {
        this.entityData.get(buildingbridges$OWNER).ifPresent(o -> tag.putUUID("BB_BearOwner", o));
        tag.putBoolean("BB_BearSit", this.entityData.get(buildingbridges$ORDERED_SIT));
        int temper = this.entityData.get(buildingbridges$TEMPER);
        if (temper >= 1) tag.putInt("BB_BearTemper", temper);
        tag.putBoolean("BB_BearTemperLocked", this.entityData.get(buildingbridges$TEMPER_LOCKED));
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED)) {
            tag.putInt("BB_BearGriefTicks", buildingbridges$griefTicks);
        } else if (buildingbridges$getTemper() == 4 && buildingbridges$griefThreshold > 0) {
            tag.putInt("BB_BearGriefSoothes",   buildingbridges$griefSoothes);
            tag.putInt("BB_BearGriefThreshold", buildingbridges$griefThreshold);
        }
        if (buildingbridges$honeyedTicks > 0) {
            tag.putInt("BB_BearHoneyedTicks", buildingbridges$honeyedTicks);
        }
        if (buildingbridges$berriedTicks > 0) {
            tag.putInt("BB_BearBerriedTicks", buildingbridges$berriedTicks);
        }
        if (buildingbridges$feedingCub) {
            tag.putBoolean("BB_BearFeedingCub", true);
        }
        if (buildingbridges$denPos != null) {
            tag.putInt("BB_BearDenX", buildingbridges$denPos.getX());
            tag.putInt("BB_BearDenY", buildingbridges$denPos.getY());
            tag.putInt("BB_BearDenZ", buildingbridges$denPos.getZ());
        }
        // Always persist home anchor — covers roamers and tamed bears whose denPos is null.
        if (buildingbridges$homePos != null) {
            tag.putInt("BB_BearHomeX", buildingbridges$homePos.getX());
            tag.putInt("BB_BearHomeY", buildingbridges$homePos.getY());
            tag.putInt("BB_BearHomeZ", buildingbridges$homePos.getZ());
        }
        if (buildingbridges$dominant) tag.putBoolean("BB_BearDominance", true);
    }

    // ================================================================
    //  3b. finalizeSpawn — anchor home territory to nearby den or spawn pos
    // ================================================================

    @Inject(method = "finalizeSpawn", at = @At("RETURN"), remap = false)
    private void buildingbridges$initHome(
            ServerLevelAccessor levelAccessor, DifficultyInstance difficulty,
            MobSpawnType spawnType, SpawnGroupData groupData, CompoundTag dataTag,
            CallbackInfoReturnable<SpawnGroupData> cir) {
        if (levelAccessor.getLevel().isClientSide()) return;
        if (buildingbridges$isTame()) return;

        // ONLY wild, world-driven spawns run the den-assignment hierarchy (which can discard the
        // bear when no cave is nearby). Command, spawn-egg, bred, summoned, spawner, etc. bears
        // must NEVER be discarded — anchor them to their spawn position as ordinary roamers.
        if (spawnType == MobSpawnType.NATURAL || spawnType == MobSpawnType.CHUNK_GENERATION) {
            // Defer the scan to the first aiStep tick — finalizeSpawn can run on a chunk-gen Worker
            // thread, where touching neighbour chunks would risk a deadlock. Discard is permitted.
            // Save spawn position as homePos fallback in case the world is saved before the scan fires.
            buildingbridges$homePos = this.blockPosition();
            buildingbridges$needsDenScan = true;
            buildingbridges$denCanDiscard = true;
        } else {
            // Runtime spawn (server thread) — anchor home immediately. Not a real den, no chain.
            buildingbridges$setHomePos(this.blockPosition());
        }
    }

    @Unique
    private BlockPos buildingbridges$scanForDen(ServerLevel level, BlockPos center) {
        Block marker = BuildingBridgesBlocks.BEAR_DEN_MARKER.get();
        for (int dx = -24; dx <= 24; dx += 2) {
            for (int dz = -24; dz <= 24; dz += 2) {
                // Only access blocks in already-loaded chunks — never force a chunk load.
                int cx = (center.getX() + dx) >> 4;
                int cz = (center.getZ() + dz) >> 4;
                if (level.getChunkSource().getChunkNow(cx, cz) == null) continue;
                for (int dy = -4; dy <= 4; dy++) {
                    BlockPos c = center.offset(dx, dy, dz);
                    if (level.getBlockState(c).is(marker)) return c;
                }
            }
        }
        return null;
    }

    /** True if fewer than the configured cap of adult bears are already homed to this den. */
    @Unique
    private boolean buildingbridges$denHasRoom(ServerLevel level, BlockPos den) {
        int max = BearConfig.DEN_MAX_ADULTS.get();
        java.util.List<com.starfish_studios.naturalist.common.entity.Bear> near =
            level.getEntitiesOfClass(com.starfish_studios.naturalist.common.entity.Bear.class,
                new net.minecraft.world.phys.AABB(den).inflate(BearConfig.HOME_RADIUS.get()),
                b -> !b.isBaby());
        int count = 0;
        for (com.starfish_studios.naturalist.common.entity.Bear b : near) {
            if (b instanceof IBearTameCompanion t && t.buildingbridges$hasDen()) {
                BlockPos bd = t.buildingbridges$getDenPos();
                if (bd != null && bd.closerThan(den, 4.0)) count++;
            }
        }
        return count < max;
    }

    /**
     * Resolves the home position for a freshly-spawned wild bear following the den hierarchy:
     * <ol>
     *   <li>Not in a den biome → home = spawn position (denless roamer).
     *   <li>An existing nearby den with room → adopt it.
     *   <li>A suitable cave nearby → carve/decorate it, spawn family, home = that den.
     *   <li>No cave → {@code noCaveSpawnPercent}% home = spawn, else {@code null} (discard).
     * </ol>
     * The bear that triggers a new den counts as one resident adult ({@code existingAdults = 1}).
     */
    @Unique
    private BlockPos buildingbridges$resolveDenHome(ServerLevel level) {
        BlockPos pos = this.blockPosition();
        if (!BearDenFeature.isDenBiome(level, pos)) {
            buildingbridges$lastResolveWasDen = false;
            return pos; // denless roamer — home = spawn pos
        }

        BlockPos existing = buildingbridges$scanForDen(level, pos);
        if (existing != null && buildingbridges$denHasRoom(level, existing)) {
            buildingbridges$lastResolveWasDen = true;
            return existing;
        }

        BlockPos created = BearDenFeature.tryFindAndPlaceDen(level, pos, this.getRandom(), 1);
        if (created != null) {
            buildingbridges$lastResolveWasDen = true;
            return created;
        }

        buildingbridges$lastResolveWasDen = false;
        if (this.getRandom().nextInt(100) < BearConfig.DEN_NO_CAVE_SPAWN_PERCENT.get()) return pos;
        return null; // signal: discard
    }

    @Override
    public void buildingbridges$tickCobwebContact(Level level, BlockPos pos) {
        if (level.isClientSide()) return;
        // Count one tick of contact even when several web blocks overlap the bear at once.
        // A gap of >1 tick means the bear left the web and re-entered → reset the dwell timer.
        if (this.tickCount != buildingbridges$lastWebTick) {
            if (this.tickCount - buildingbridges$lastWebTick > 1) buildingbridges$webStuckTicks = 0;
            buildingbridges$lastWebTick = this.tickCount;
            buildingbridges$webStuckTicks++;
        }
        int chance = BearConfig.BEAR_COBWEB_BREAK_CHANCE.get();
        if (chance > 0
                && buildingbridges$webStuckTicks >= BearConfig.BEAR_COBWEB_BREAK_TICKS.get()
                && this.getRandom().nextInt(100) < chance
                && level.getBlockState(pos).is(Blocks.COBWEB)) {
            level.destroyBlock(pos, false); // break the web (no string drop); bear pushes free
            buildingbridges$webStuckTicks = 0;
        }
    }

    // ================================================================
    //  4. AI goals
    // ================================================================

    @Inject(method = "registerGoals", at = @At("TAIL"), remap = false)
    private void buildingbridges$addTameGoals(CallbackInfo ci) {
        PathfinderMob self = (PathfinderMob)(Object) this;
        // Replace Naturalist's native Bear$BearFloatGoal with one that stands down while the
        // fish-hunt goal is diving — the native float jump is the ONLY thing pinning the bear to
        // the water surface, so suppressing it during a dive is what lets the bear actually sink.
        this.goalSelector.removeAllGoals(g -> g instanceof FloatGoal);
        this.goalSelector.addGoal(0, new NaturalistBearFloatGoal(self));
        this.goalSelector.addGoal(1, new NaturalistBearRiderGoal(self));
        this.goalSelector.addGoal(2, new NaturalistBearSitGoal(self));
        // Ground pickup is the TOP forage priority (Piglin-style): the bear goes for honey/food/
        // berries lying on the ground BEFORE following a player who is holding tempt items.
        // Registered ahead of the companion-follow goals so it wins the priority-3 arbitration,
        // and priority 3 preempts native BearTemptGoal (priority 4) — so a held tempt item is
        // only followed once there's nothing left to pick up off the ground.
        this.goalSelector.addGoal(3, new NaturalistBearDevourHoneyGoal(self));
        // GroundFoodGoal forages dropped food/berries. An adult also has a chance, when it picks up
        // food with a cub nearby, to carry it to the cub instead of eating it (its deliver branch).
        this.goalSelector.addGoal(3, new NaturalistBearGroundFoodGoal(self));
        // Honey-driven companion goals (no explicit follow command — behaviour driven by IS_HONEYED + temper):
        this.goalSelector.addGoal(3, new NaturalistBearFollowWhenHoneyed(self));      // temper 1, IS_HONEYED → direct follow
        this.goalSelector.addGoal(3, new NaturalistBearHoneyApproachGoal(self));       // temper 2+3, owner holds honey → approach
        this.goalSelector.addGoal(4, new NaturalistBearTetherGoal(self));              // temper 2, IS_HONEYED → stay within tether range
        this.goalSelector.addGoal(4, new NaturalistBearHoneyInterestGoal(self));
        // Wild bear ecosystem: flee angry bees (priority 4 preempts raid at 5 when bees already enraged)
        this.goalSelector.addGoal(4, new NaturalistBearFleeBeeGoal(self));
        // Wild adults raid beehives with honey — dropped honeycomb is picked up by DevourHoneyGoal
        this.goalSelector.addGoal(5, new NaturalistBearBeehiveRaidGoal(self));
        // Aquatic hunting: adults swim/dive for fish, then carry the catch ashore to eat it.
        // Registered at priority 1 — it MUST outrank the native Bear melee-attack goal (priority 2)
        // so that when the generic prey goals target an in-water fish, this goal wins the MOVE flag
        // and dives for it, instead of the melee goal floating at the surface trying to ground-path
        // to a target it can never reach. Its own cooldown + 40% roll + hunt cooldown keep it from
        // firing constantly; it only engages when a fish is actually in water nearby.
        this.goalSelector.addGoal(1, new NaturalistBearFishHuntGoal(self));

        // Cub fix: Naturalist's DistancedFollowParentGoal claims NO movement flags (like
        // vanilla FollowParentGoal), so it constantly re-paths the cub toward its parent and
        // stomps the navigation our pickup goals issue — the cub oscillates and never reaches
        // dropped honey/food/berries, so it never eats. Swap it for a MOVE-claiming version
        // that participates in goal arbitration; the pickup goals (better priority) preempt it.
        this.goalSelector.removeAllGoals(g ->
            g instanceof com.starfish_studios.naturalist.common.entity.core.ai.goal.DistancedFollowParentGoal);
        this.goalSelector.addGoal(6, new NaturalistBearCubFollowParentGoal(self, 1.15D));
        // Replace vanilla BabyPanicGoal: cubs now 50/50 rage (attack) or flee on threat sight.
        // Priority 2 preempts foraging (3+) so a nearby threat takes precedence over food.
        this.goalSelector.removeAllGoals(g -> g.getClass().getSimpleName().equals("BabyPanicGoal"));
        this.goalSelector.addGoal(2, new NaturalistBearCubReactionGoal(self));
        // Parent-side soft follow: adults drift back toward nearby cubs when idle.
        // Priority 7 (lowest) so every eating/foraging/raiding/flee goal preempts it.
        this.goalSelector.addGoal(7, new NaturalistBearFollowCubGoal(self, 0.9D));
        // Territorial standoff: when two wild temper-4/5 adults are nearby and idle, they rear up
        // and trade non-lethal blows until one hits 1 heart (that one loses, -1 temper). The goal
        // drives the whole fight itself (approach + grapple + capped damage), so it MUST own MOVE.
        // Priority 2 = same tier as Naturalist's BearMeleeAttackGoal. Once start() runs we
        // immediately call setTarget(opponent) on both bears, which would normally activate the
        // melee goal and preempt anything weaker. By registering at 2 and holding MOVE first,
        // the melee goal cannot displace us (same priority, already-running goal keeps the flag).
        this.goalSelector.addGoal(2, new NaturalistBearStandoffGoal(self));
        // Shore-seeking: drives a bear out of water when it has no active reason to be there
        // (e.g. after a hunt ends and the bear is still floating at the surface). Priority 8
        // is below every active goal but preempts den-return (9), so the bear exits first.
        this.goalSelector.addGoal(8, new NaturalistBearSeekShoreGoal(self));
        // Den sleep-return: 75% chance wild bears with a den navigate back to it before sleeping.
        // No-den bears and tamed bears silently skip this (canUse guards both).
        // Priority 9 is below all active behaviours but above the native BearSleepGoal so it
        // pre-empts sleep and holds MOVE until the bear arrives (or times out → sleep in place).
        this.goalSelector.addGoal(9, new NaturalistBearReturnToDenGoal(self));
        // Day-time home return: fires when a wild bear has strayed 60+ blocks from its den anchor
        // (e.g. after a long chase is abandoned). Works alongside restrictTo — vanilla stroll only
        // picks points inside the restriction, but this goal actively navigates back from far away.
        this.goalSelector.addGoal(9, new NaturalistBearReturnHomeGoal(self, 1.0D));
        // Cubs with a den stay within 16 blocks of it; tamed cubs are unaffected.
        this.goalSelector.addGoal(7, new NaturalistBearCubDenWanderGoal(self));
        // Den defence (two-phase): detects intruders in the den sphere → navigates home →
        // only attacks when home + direct LOS. Priority 7 preempts wandering (8) but yields
        // to all active tasks (foraging 3, raiding 5, standoff 6) so the bear finishes first.
        this.goalSelector.addGoal(7, new NaturalistBearDenDefenseGoal(self));

        this.targetSelector.addGoal(1, new NaturalistBearProtectCubGoal(self));
        this.targetSelector.addGoal(1, new NaturalistBearGuardCubGoal(self));
        // Tamed counterpart to GuardCubGoal (wild-only) — tamed bears never reach the temper
        // ceiling that gives wild bears blanket on-sight hostility, so this is what makes a
        // tamed bear proactively wary of a non-owner player near its cub (see class javadoc).
        this.targetSelector.addGoal(1, new NaturalistBearTamedCubGuardGoal(self));
        this.targetSelector.addGoal(2, new NaturalistBearDefendOwnerGoal(self));
        this.targetSelector.addGoal(2, new NaturalistBearOwnerHurtTargetGoal(self));
        this.targetSelector.addGoal(2, new NaturalistBearHoneyAggroTargetGoal(self));
        this.targetSelector.addGoal(2, new NaturalistBearThreatTargetGoal(self));
        this.targetSelector.addGoal(3, new NaturalistBearFoodRaidTargetGoal(self, this));
        this.targetSelector.addGoal(3, new NaturalistBearWanderPreyTargetGoal(self));
        this.targetSelector.addGoal(3, new NaturalistBearArmedRaiderReactGoal(self));
        // Enraged (temper LOCKED) wild bears are permanently hostile — target any player on sight.
        // Non-locked temper-5 ("Protective") bears are NOT included: they defend cubs through
        // native Naturalist AI only and rage solely when attacking, never aggroing on sight.
        IBearTameCompanion selfTame = this;
        this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(
            self, Player.class, 10, true, false,
            p -> !selfTame.buildingbridges$isTame() && selfTame.buildingbridges$isTemperLocked()));
    }

    // ================================================================
    //  4b. No item pickup while eating — a bear mid-eat-animation cannot
    //      receive (pick up) ANY item until the chew finishes. The pickup
    //      goals already gate on isEating(); this also closes the native
    //      collision/loot-pickup path so the rule holds for every item.
    // ================================================================

    @Inject(method = "pickUpItem", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$blockNativePickup(
            net.minecraft.world.entity.item.ItemEntity item, CallbackInfo ci) {
        // Block ALL native pickup of our custom food/honey/berry items.
        // Minecraft's native item-pickup path in aiStep() runs BEFORE GoalSelector.tick(),
        // so if wantsToPickUp() returns true for cod/salmon/etc., the item is consumed by
        // the native BearPickupFoodAndSitGoal before our GroundFoodGoal even scans for it.
        // Our goals handle pickup directly (shrink the ItemEntity stack + set MAINHAND
        // explicitly) and never call pickUpItem, so blocking it here doesn't affect them.
        ItemStack stack = item.getItem();
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(stack)
                || NaturalistBearDevourHoneyGoal.isBearFood(stack)
                || NaturalistBearDevourHoneyGoal.isBearBerry(stack)) {
            ci.cancel();
            return;
        }
        // Also block all other items while mid-eat-animation.
        if (((com.starfish_studios.naturalist.common.entity.Bear)(Object) this).isEating()) {
            ci.cancel();
        }
    }

    // ================================================================
    //  4c. Suppress native spit-on-hurt while carrying a fish catch
    // ================================================================

    // Naturalist's Bear.hurt() spits whatever is in MAINHAND onto the ground on EVERY server-side
    // hit (BEAR_SPIT + new ItemEntity + clear MAINHAND), then calls super.hurt(). During a fish
    // hunt the catch lives in BOTH the goal's caughtStack field AND MAINHAND; the spit drops the
    // MAINHAND copy, then the goal's RETURN reassert refills MAINHAND from caughtStack next tick →
    // the dropped item PLUS the restored copy = a DUPLICATED fish. (This is the user-reported
    // "the damage drops the item before the hold fish drops, so it duplicates".)
    //
    // Fix: stash + empty MAINHAND on hurt HEAD so the native spit branch (guarded by
    // !getMainHandItem().isEmpty()) is skipped entirely, then restore it on hurt RETURN. The catch
    // never enters the world via the spit, so there is nothing for the reassert to duplicate.
    //
    // Bear declares its own hurt() (the spit override), so this @Inject targets a method the class
    // actually declares — safe under Mixin 0.8.5 (no inherited-method injection failure).
    @Inject(method = "hurt", at = @At("HEAD"), remap = false)
    private void buildingbridges$stashCatchBeforeHurt(
            DamageSource src, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (buildingbridges$fishHunting && !this.getMainHandItem().isEmpty()) {
            buildingbridges$spitGuard = this.getMainHandItem();
            this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
    }

    @Inject(method = "hurt", at = @At("RETURN"), remap = false)
    private void buildingbridges$restoreCatchAfterHurt(
            DamageSource src, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (buildingbridges$spitGuard.isEmpty()) return;
        if (this.isDeadOrDying()) {
            // The hit was lethal — die()/dropEquipment already ran while MAINHAND was empty, so the
            // catch wasn't dropped by vanilla. Spit it out once here so a killing blow still yields
            // exactly ONE fish (matching native behaviour), never zero and never two.
            this.buildingbridges$spitOut(buildingbridges$spitGuard);
        } else if (this.getMainHandItem().isEmpty()) {
            // Bear survived — put the catch back. The goal's reassert then sees it present and
            // does NOT re-grab from caughtStack, so no duplicate is created.
            this.setItemSlot(EquipmentSlot.MAINHAND, buildingbridges$spitGuard);
        }
        buildingbridges$spitGuard = ItemStack.EMPTY;
    }

    // ================================================================
    //  5. Interaction — owner controls only (sit/mount).
    //     Honey, food, and berries must be DROPPED on the ground; the bear
    //     picks them up via DevourHoneyGoal / GroundFoodGoal. Right-click
    //     feeding is intentionally disabled for ALL bears (adults, cubs,
    //     tamed, wild) so the ground-pickup flow is the only path.
    // ================================================================

    @Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true, remap = false)
    private void buildingbridges$handleInteract(
            Player player, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {

        ItemStack item = player.getItemInHand(hand);

        // Eating bears are entirely non-interactive — they're focused on food.
        // Damage still reaches the bear normally; the eating goals handle interruption on hurt.
        if (((com.starfish_studios.naturalist.common.entity.Bear)(Object) this).isEating()) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }

        // Shearing — adult bears only. Docile (1) and Calm (2) bears tolerate a shear (shear
        // snip + a mild ambient grunt), stepping up one temper level each time. From Neutral (3)
        // on, bears refuse outright: no fur, an aggressive warning growl instead of the shear
        // sound/grunt, another temper bump, and — wild bears only — a chance they turn and
        // attack the shearer. (Beast Fur is also obtainable as a naturalist:fur death-drop
        // replacement — see NaturalistBearGrizzlyOverrideHandler#onFurDrop.) A sleeping bear
        // never notices the shear enough to get riled up — it still yields fur (or refuses, per
        // the same temper threshold) but the temper bump is skipped entirely while asleep.
        if (item.is(Tags.Items.SHEARS) && !this.isBaby()) {
            if (this.level().isClientSide()) { cir.setReturnValue(InteractionResult.SUCCESS); return; }

            boolean asleep = ((com.starfish_studios.naturalist.common.entity.Bear)(Object) this).isSleeping();
            int temperBeforeShear = buildingbridges$getTemper();
            item.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));

            if (temperBeforeShear <= 2) {
                if (buildingbridges$shearCooldown <= 0) {
                    if (ModList.get().isLoaded("alexsmobs")) {
                        net.minecraft.world.item.Item bearFur = ForgeRegistries.ITEMS
                                .getValue(new ResourceLocation("alexsmobs", "bear_fur"));
                        if (bearFur != null && bearFur != Items.AIR) {
                            this.spawnAtLocation(new ItemStack(bearFur, this.getRandom().nextInt(3) + 1));
                        }
                    }
                    buildingbridges$shearCooldown = 6000;
                }
                this.playSound(SoundEvents.SHEEP_SHEAR, 1.0f, 1.0f);
                this.playSound(SoundEvents.POLAR_BEAR_AMBIENT, 1.0f,
                        0.9f + this.getRandom().nextFloat() * 0.2f);
                if (!asleep) {
                    int cap = this.entityData.get(buildingbridges$IS_TAME) ? 3 : 4;
                    this.entityData.set(buildingbridges$TEMPER, Math.min(temperBeforeShear + 1, cap));
                }
            } else {
                // Neutral+ — refused, no fur regardless of cooldown state.
                this.playSound(SoundEvents.POLAR_BEAR_WARNING, 1.0f, 0.9f);
                if (!asleep && !this.entityData.get(buildingbridges$TEMPER_LOCKED)) {
                    int cap = this.entityData.get(buildingbridges$IS_TAME) ? 3 : 4;
                    this.entityData.set(buildingbridges$TEMPER, Math.min(temperBeforeShear + 1, cap));
                }
                if (!asleep && !this.buildingbridges$isTame()
                        && this.getRandom().nextInt(100) < BearConfig.SHEAR_ATTACK_PERCENT.get()) {
                    this.setTarget(player);
                }
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }

        // Block hand-feeding for ALL bears, ALL item types, ALL states.
        if (NaturalistBearDevourHoneyGoal.isHoneyItem(item)
                || NaturalistBearDevourHoneyGoal.isBearFood(item)
                || NaturalistBearDevourHoneyGoal.isBearBerry(item)) {
            cir.setReturnValue(InteractionResult.SUCCESS);
            return;
        }

        boolean tame = this.buildingbridges$isTame();

        // Owner controls. Shears and native food fall through to Bear.
        // Plain RMC   = mount  (no Shift → no immediate dismount conflict)
        // Shift + RMC = toggle Sit ↔ Wander
        if (tame
                && player.getUUID().equals(this.buildingbridges$getOwnerUUID())
                && !item.is(Tags.Items.SHEARS)
                && !this.isFood(item)) {
            if (this.level().isClientSide()) { cir.setReturnValue(InteractionResult.SUCCESS); return; }
            if (player.isSecondaryUseActive()) {
                // Shift+RMC: toggle Sit ↔ Wander
                boolean nowSitting = !this.entityData.get(buildingbridges$ORDERED_SIT);
                this.entityData.set(buildingbridges$ORDERED_SIT, nowSitting);
                com.starfish_studios.naturalist.common.entity.Bear natBearRef =
                    (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
                if (nowSitting) {
                    this.getNavigation().stop();
                } else {
                    if (natBearRef.isSleeping()) natBearRef.setSleeping(false);
                    natBearRef.setSitting(false);
                }
                player.displayClientMessage(Component.literal(nowSitting ? "Sit." : "Wander."), true);
            } else if (!this.isBaby() && this.getPassengers().isEmpty()
                    && this.buildingbridges$getTemper() <= 2) {
                // Plain RMC: mount.
                // Wake + un-sit first: startRiding returns false on sleeping vehicles,
                // and a sitting bear clips the player for one tick via positionRider.
                com.starfish_studios.naturalist.common.entity.Bear natBearRef =
                    (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
                this.entityData.set(buildingbridges$ORDERED_SIT, false);
                if (natBearRef.isSleeping()) natBearRef.setSleeping(false);
                natBearRef.setSitting(false);
                player.startRiding(this, true);
            }
            cir.setReturnValue(InteractionResult.SUCCESS);
        }
    }

    // ================================================================
    //  6. aiStep — countdowns + temper management
    // ================================================================

    @Inject(method = "aiStep", at = @At("TAIL"), remap = false)
    private void buildingbridges$tickTimers(CallbackInfo ci) {
        if (this.level().isClientSide()) {
            // tickHeadTurn() runs inside aiStep() before this TAIL inject and overwrites
            // yBodyRot based on entity velocity — causing the bear to visually spin mid-standoff
            // even though the server has locked its facing.  yRot is correctly maintained by the
            // server (sent via entity tracker), so snap both body-rot values and yHeadRot to it
            // so the renderer sees a constant angle for all partialTick values.
            if (this.entityData.get(buildingbridges$IS_STANDOFF)) {
                float lockedYaw = this.getYRot();
                this.yBodyRot  = lockedYaw;
                this.yBodyRotO = lockedYaw;
                this.yHeadRot  = lockedYaw;
            }
            return;
        }

        // Deferred den-assignment hierarchy (flagged in finalizeSpawn, run here on the server
        // thread where chunk access is safe). Runs once per wild bear on its first tick.
        if (buildingbridges$needsDenScan && this.level() instanceof ServerLevel buildingbridges$sl) {
            buildingbridges$needsDenScan = false;
            if (!buildingbridges$isTame() && !buildingbridges$hasDen()) {
                BlockPos buildingbridges$home = buildingbridges$resolveDenHome(buildingbridges$sl);
                if (buildingbridges$home == null) {
                    if (buildingbridges$denCanDiscard) {
                        this.discard(); // new natural spawn, no cave, lost the roamer roll — remove
                        return;
                    }
                    // Loaded / pre-existing bear: never cull, anchor as a roamer at current position.
                    buildingbridges$setHomePos(this.blockPosition());
                } else if (buildingbridges$lastResolveWasDen) {
                    buildingbridges$setDenPos(buildingbridges$home); // real cave — hasDen() = true
                } else {
                    buildingbridges$setHomePos(buildingbridges$home); // roamer — hasDen() = false
                }
            }
        }

        // Shared nearest-player scan — refreshed once per 10 ticks at range 20.
        // All per-tick/per-10-tick/per-60-tick callers below read from this cache.
        // Range-gated callers check distanceToSqr against their own radius after reading.
        if (this.tickCount % 10 == 0) {
            buildingbridges$nearestPlayerCache = this.level().getNearestPlayer(this, 20.0);
        }

        // Lazy-init temper from UUID on first server tick after spawn/load.
        // Cubs are exempt — they carry no temper until they grow up. When isBaby() flips
        // false the temper is still 0, so this block fires on the very next tick and
        // assigns the adult temper naturally.
        // Difficulty gate: Peaceful caps at NEUTRAL (3); Easy reduces HOSTILE probability
        // to ~1-in-7 (vs 1-in-4 on Normal/Hard); Normal/Hard use the full 1–4 range.
        if (this.entityData.get(buildingbridges$TEMPER) == 0 && !this.isBaby()) {
            long uuidBits = Math.abs(this.getUUID().getLeastSignificantBits());
            int initTemper;
            Difficulty diff = this.level().getDifficulty();
            if (diff == Difficulty.PEACEFUL) {
                initTemper = (int)(uuidBits % 3) + 1;           // 1–3 only
            } else if (diff == Difficulty.EASY) {
                long raw7 = uuidBits % 7;                        // 0–6
                initTemper = raw7 == 6 ? 4 : (int)(raw7 % 3) + 1; // {1,2,3 each 2/7; 4 = 1/7}
            } else {
                initTemper = (int)(uuidBits % 4) + 1;           // 1–4 normal
            }
            this.entityData.set(buildingbridges$TEMPER, initTemper);
        }

        // Reliable eat animation. Native Bear.handleEating() only BEGINS eating on a 1-in-80
        // random roll per tick AND only while the bear is ALREADY sitting. Food the bear grabs
        // via the native pickup goal (which does NOT sit) therefore usually never gets eaten —
        // it lingers in-hand and is eventually dropped/lost ("collects it but doesn't eat it").
        // So whenever a bear holds edible food and isn't already eating, force it to BOTH sit
        // and eat. This covers every pickup path (native or our goals) and self-heals if some
        // other code resets sit/eat mid-chew, since it re-asserts every tick until consumed.
        com.starfish_studios.naturalist.common.entity.Bear buildingbridges$self =
            (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
        // Intercept: if the native BearPickupFoodAndSitGoal started eating while the bear
        // already had a target, abort immediately and drop the item. Our canUse() guards
        // can't reach that goal (inner class), so we catch it here in the same tick.
        // Skipped while fish-hunting: the fish-hunt goal owns the eat/sit/MAINHAND lifecycle of
        // its catch — spawning it here while the goal still holds a caughtStack copy would
        // duplicate the fish (drop here + goal's RETURN reassert refills MAINHAND).
        if (buildingbridges$self.isEating() && this.getTarget() != null
                && !buildingbridges$fishHunting) {
            ItemStack buildingbridges$illegalEat = this.getMainHandItem();
            if (!buildingbridges$illegalEat.isEmpty()
                    && (NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$illegalEat)
                        || NaturalistBearDevourHoneyGoal.isBearFood(buildingbridges$illegalEat)
                        || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$illegalEat))) {
                buildingbridges$self.eat(false);
                if (buildingbridges$self.isSitting()) buildingbridges$self.setSitting(false);
                this.spawnAtLocation(buildingbridges$illegalEat);
                this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            }
        }

        // Legitimate eating (started without a target) clears any new target until the
        // animation finishes — bears must finish eating before they can engage.
        if (buildingbridges$self.isEating() && this.getTarget() != null) {
            this.setTarget(null);
        }

        // Reliable eat animation. Only fires when the bear has NO active target — never
        // start eating during combat. Native BearPickupFoodAndSitGoal cases are caught
        // by the intercept above.
        // Skipped while feeding a cub: the bear is carrying this food to hand to a cub, not eating it.
        // Skipped while fish-hunting or in water: the bear must carry its catch to dry land first
        // (the eat animation can't play while submerged), so the fish-hunt goal owns the final eat.
        if (!buildingbridges$self.isEating() && !buildingbridges$self.isSleeping()
                && this.getTarget() == null && !buildingbridges$feedingCub
                && !buildingbridges$fishHunting && !this.isInWater()) {
            ItemStack buildingbridges$held = this.getMainHandItem();
            if (!buildingbridges$held.isEmpty()
                    && (NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$held)
                        || NaturalistBearDevourHoneyGoal.isBearFood(buildingbridges$held)
                        || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$held))) {
                if (!buildingbridges$self.isSitting()) buildingbridges$self.setSitting(true);
                buildingbridges$self.eat(true);
            }
        }

        // Forage break-off: a bear locked onto a combat target will, very rarely, abandon the fight
        // to eat nearby dropped honey/food. This is the main way a hostile (temper 4+) bear — which
        // almost always has a target from its on-sight aggro — can still be lured into eating honey
        // and softened. It clears the target and opens a short window during which the aggro goals
        // stand down (buildingbridges$isForagingBreakoff) so the bear can actually reach the item;
        // once it starts eating, the "clear target while eating" logic above keeps it uninterrupted.
        if (buildingbridges$forageBreakoffTicks <= 0 && this.getTarget() != null && !this.isBaby()
                && !buildingbridges$self.isEating() && !buildingbridges$self.isSleeping()
                && !this.isInWater() && !buildingbridges$fishHunting
                && !buildingbridges$isOrderedToSit() && !this.isVehicle()
                && this.tickCount % 20 == 0
                && BearConfig.FORAGE_BREAKOFF_PERCENT.get() > 0
                && this.getRandom().nextInt(100) < BearConfig.FORAGE_BREAKOFF_PERCENT.get()
                && (NaturalistBearDevourHoneyGoal.hasHoneyNearby(buildingbridges$self)
                    || NaturalistBearGroundFoodGoal.hasFoodNearby(buildingbridges$self))) {
            buildingbridges$forageBreakoffTicks = 200; // ~10 s to reach + start eating the item
            this.setTarget(null);
        }

        if (buildingbridges$honeyedTicks > 0 && --buildingbridges$honeyedTicks == 0) {
            this.entityData.set(buildingbridges$IS_HONEYED, false);
        } else if (buildingbridges$honeyedTicks == 0 && this.entityData.get(buildingbridges$IS_HONEYED)) {
            // Safety: IS_HONEYED is true but the countdown is already 0 — clear it immediately.
            // This guards against any edge case (reload, missed decrement) that leaves the
            // flag stuck without a running countdown, which would cause a permanent overlay.
            this.entityData.set(buildingbridges$IS_HONEYED, false);
        }
        if (buildingbridges$berriedTicks > 0 && --buildingbridges$berriedTicks == 0) {
            this.entityData.set(buildingbridges$IS_BERRIED, false);
        } else if (buildingbridges$berriedTicks == 0 && this.entityData.get(buildingbridges$IS_BERRIED)) {
            this.entityData.set(buildingbridges$IS_BERRIED, false);
        }
        if (buildingbridges$grabAnimTicks > 0 && --buildingbridges$grabAnimTicks == 0) {
            this.entityData.set(buildingbridges$IS_GRABBING, false);
        }
        if (buildingbridges$cubProtectTicks > 0) buildingbridges$cubProtectTicks--;
        if (buildingbridges$wildHoneyPendingTicks > 0) buildingbridges$wildHoneyPendingTicks--;
        if (buildingbridges$mountedAttackCooldown > 0) buildingbridges$mountedAttackCooldown--;
        if (buildingbridges$shearCooldown > 0) buildingbridges$shearCooldown--;
        if (buildingbridges$forageBreakoffTicks > 0) buildingbridges$forageBreakoffTicks--;
        if (buildingbridges$wakeLockTicks > 0) buildingbridges$wakeLockTicks--;
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED) && buildingbridges$griefTicks > 0) {
            buildingbridges$griefTicks--;
            if (buildingbridges$griefTicks == 0) {
                // 3-day grief window expired — Enraged ends automatically.
                // Check if a cub is still nearby: yes → Protective (5, not locked); no → Aggressive (4).
                // On Peaceful the exception (locked rage) has passed — settle back to NEUTRAL (3).
                this.entityData.set(buildingbridges$TEMPER_LOCKED, false);
                boolean buildingbridges$hasCub = !this.level().getEntitiesOfClass(
                    com.starfish_studios.naturalist.common.entity.Bear.class,
                    this.getBoundingBox().inflate(16.0, 8.0, 16.0),
                    e -> e.isBaby() && e != (Object) this
                ).isEmpty();
                boolean buildingbridges$peaceful = this.level().getDifficulty() == Difficulty.PEACEFUL;
                this.entityData.set(buildingbridges$TEMPER, buildingbridges$peaceful ? 3 : buildingbridges$hasCub ? 5 : 4);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                        this.getX(), this.getY() + this.getBbHeight() * 0.8D, this.getZ(),
                        6, 0.6D, 0.6D, 0.6D, 0.02D);
                }
            }
        }

        // Cache the four synced data values that this sniff-management block reads 3× each.
        // SynchedEntityData.get() is a map lookup — one cache here saves ~10 redundant reads/tick.
        com.starfish_studios.naturalist.common.entity.Bear buildingbridges$sniffBear =
            (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
        final boolean buildingbridges$snIsTame    = this.entityData.get(buildingbridges$IS_TAME);
        final boolean buildingbridges$snIsHoneyed = this.entityData.get(buildingbridges$IS_HONEYED);
        final boolean buildingbridges$snIsSit     = this.entityData.get(buildingbridges$ORDERED_SIT);
        final boolean buildingbridges$snIsLocked  = this.entityData.get(buildingbridges$TEMPER_LOCKED);
        final int     buildingbridges$snTemper    = buildingbridges$getTemper();

        // Eating ALWAYS takes precedence over sniffing.
        if (buildingbridges$sniffBear.isEating() && buildingbridges$sniffBear.isSniffing()) {
            buildingbridges$sniffBear.setSniffing(false);
        }

        // Wild temper 4-5: suppress sniff/follow entirely. Once HoneyAggroTargetGoal sets an
        // attack target, BearMeleeAttackGoal's higher-priority MOVE flag preempts BearTemptGoal.
        if (!buildingbridges$snIsTame
                && buildingbridges$snTemper >= 4
                && buildingbridges$sniffBear.isSniffing()) {
            buildingbridges$sniffBear.setSniffing(false);
        }

        // Tamed sitting bears: play sniff animation toward nearby honey/berry holders.
        if (buildingbridges$snIsTame
                && buildingbridges$snIsSit
                && !buildingbridges$sniffBear.isEating()
                && !buildingbridges$sniffBear.isSleeping()
                && this.tickCount % 10 == 0) {
            Player buildingbridges$nearby = (buildingbridges$nearestPlayerCache != null
                    && buildingbridges$nearestPlayerCache.distanceToSqr(this) <= 36.0)
                    ? buildingbridges$nearestPlayerCache : null;
            boolean buildingbridges$shouldSniff = false;
            if (buildingbridges$nearby != null) {
                ItemStack buildingbridges$mh = buildingbridges$nearby.getMainHandItem();
                ItemStack buildingbridges$oh = buildingbridges$nearby.getOffhandItem();
                buildingbridges$shouldSniff =
                    NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$mh)
                    || NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$oh)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$mh)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$oh);
            }
            buildingbridges$sniffBear.setSniffing(buildingbridges$shouldSniff);
        }

        // IS_HONEYED mesmerized state: extend sniff detection to 20 blocks for temper 1-3 bears.
        if (buildingbridges$snIsHoneyed
                && buildingbridges$snTemper <= 3
                && !buildingbridges$snIsSit
                && !buildingbridges$sniffBear.isEating()
                && !buildingbridges$sniffBear.isSleeping()
                && this.tickCount % 10 == 0) {
            Player buildingbridges$hNearby = buildingbridges$nearestPlayerCache;
            if (buildingbridges$hNearby != null) {
                ItemStack buildingbridges$hMH = buildingbridges$hNearby.getMainHandItem();
                ItemStack buildingbridges$hOH = buildingbridges$hNearby.getOffhandItem();
                boolean buildingbridges$honeySeen =
                    NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$hMH)
                    || NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$hOH)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$hMH)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$hOH);
                if (buildingbridges$honeySeen && !buildingbridges$sniffBear.isSniffing()) {
                    buildingbridges$sniffBear.setSniffing(true);
                }
            }
        }

        // Tamed temper-3: occasionally loses interest mid-follow (50% break every 3 s).
        // Suppressed during IS_HONEYED — mesmerized bears follow persistently.
        if (buildingbridges$snIsTame
                && buildingbridges$snTemper == 3
                && !buildingbridges$snIsSit
                && !buildingbridges$snIsHoneyed
                && buildingbridges$sniffBear.isSniffing()
                && this.tickCount % 60 == 0
                && this.getRandom().nextFloat() > 0.50F) {
            buildingbridges$sniffBear.setSniffing(false);
            this.getNavigation().stop();
        }

        // Sniff hygiene — every 5 ticks as the final arbiter.
        // Throttled from every tick: phantom sniffing now clears within 0.25 s (imperceptible)
        // while halving the getNearestPlayer scan cost vs. the per-tick version.
        if (buildingbridges$sniffBear.isSniffing() && this.tickCount % 5 == 0) {
            double buildingbridges$sniffRange = buildingbridges$snIsHoneyed ? 20.0 : 8.0;
            double buildingbridges$sniffRangeSq = buildingbridges$sniffRange * buildingbridges$sniffRange;
            Player buildingbridges$sniffP = (buildingbridges$nearestPlayerCache != null
                    && buildingbridges$nearestPlayerCache.distanceToSqr(this) <= buildingbridges$sniffRangeSq)
                    ? buildingbridges$nearestPlayerCache : null;
            boolean buildingbridges$validSniff = false;
            if (buildingbridges$sniffP != null) {
                ItemStack buildingbridges$sMH = buildingbridges$sniffP.getMainHandItem();
                ItemStack buildingbridges$sOH = buildingbridges$sniffP.getOffhandItem();
                buildingbridges$validSniff =
                    NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$sMH)
                    || NaturalistBearDevourHoneyGoal.isHoneyItem(buildingbridges$sOH)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$sMH)
                    || NaturalistBearDevourHoneyGoal.isBearBerry(buildingbridges$sOH);
            }
            if (!buildingbridges$validSniff) {
                buildingbridges$sniffBear.setSniffing(false);
            }
        }

        // Stuck-sit recovery — two failure modes:
        //
        // Case A — natural sit never cleared: Naturalist's own eat goals call setSitting(true)
        //   but may not call setSitting(false) if interrupted externally. If the bear is sitting,
        //   not eating, and not ordered to sit, nothing owns that state — clear it immediately.
        //
        // Case B — ordered sit broken by knockback: the sit goal stops navigation, so any
        //   significant horizontal velocity while ORDERED_SIT=true means an external force
        //   (attack knockback, explosion, etc.) moved the bear. Break the order so the bear
        //   can react rather than staying frozen in a helpless pose during combat.
        com.starfish_studios.naturalist.common.entity.Bear buildingbridges$sitRef =
            (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
        if (buildingbridges$sitRef.isSitting()) {
            boolean buildingbridges$eating   = buildingbridges$sitRef.isEating();
            boolean buildingbridges$sleeping = buildingbridges$sitRef.isSleeping();
            if (!buildingbridges$snIsSit && !buildingbridges$eating && !buildingbridges$sleeping) {
                buildingbridges$sitRef.setSitting(false);
            } else if (buildingbridges$snIsSit
                    && this.getDeltaMovement().horizontalDistanceSqr() > 0.04) {
                this.entityData.set(buildingbridges$ORDERED_SIT, false);
                buildingbridges$sitRef.setSitting(false);
            }
        }

        // Owner-protection rules for tamed bears.
        if (buildingbridges$snIsTame) {
            Optional<UUID> ownerOpt = this.entityData.get(buildingbridges$OWNER);
            if (ownerOpt.isPresent()) {
                UUID ownerUUID = ownerOpt.get();

                // Hard safety-net: a tamed bear never targets its owner, EXCEPT during
                // the brief cub-protect window (owner hurt a cub — brief retaliation allowed).
                // Ownership is never removed; this is temporary and resolves in ~10 s.
                if (this.getTarget() instanceof Player p && ownerUUID.equals(p.getUUID())
                        && buildingbridges$cubProtectTicks <= 0) {
                    this.setTarget(null);
                }

                // Owner-inflicted damage: raise temper but stay tamed, don't retaliate.
                int hurtTimestamp = this.getLastHurtByMobTimestamp();
                if (hurtTimestamp != buildingbridges$lastOwnerHurtProcessed) {
                    LivingEntity attacker = this.getLastHurtByMob();
                    if (attacker instanceof Player p && ownerUUID.equals(p.getUUID())) {
                        buildingbridges$lastOwnerHurtProcessed = hurtTimestamp;
                        buildingbridges$modifyTemper(1); // annoyance, but still loyal
                    }
                }
            }
        }

        // Temper-2 riding: alternate cooperative / stubborn steering windows so the rider
        // has partial but unreliable control. The synced flag IS_STEER_COOP is read by
        // getControllingPassenger() on both client and server to keep input in sync.
        if (this.buildingbridges$isTame() && this.isVehicle()
                && this.buildingbridges$getTemper() == 2) {
            if (buildingbridges$steerCoopTicks > 0) {
                buildingbridges$steerCoopTicks--;
                if (!this.entityData.get(buildingbridges$IS_STEER_COOP))
                    this.entityData.set(buildingbridges$IS_STEER_COOP, true);
            } else if (buildingbridges$steerStubTicks > 0) {
                buildingbridges$steerStubTicks--;
                if (this.entityData.get(buildingbridges$IS_STEER_COOP))
                    this.entityData.set(buildingbridges$IS_STEER_COOP, false);
            } else {
                // Roll a new window — roughly 60 % cooperative, 40 % stubborn.
                if (this.getRandom().nextFloat() < 0.6F) {
                    int coopMin = BearConfig.STEER_COOP_MIN.get();
                    int coopMax = Math.max(coopMin, BearConfig.STEER_COOP_MAX.get());
                    buildingbridges$steerCoopTicks = coopMin + this.getRandom().nextInt(coopMax - coopMin + 1);
                } else {
                    int stubMin = BearConfig.STEER_STUB_MIN.get();
                    int stubMax = Math.max(stubMin, BearConfig.STEER_STUB_MAX.get());
                    buildingbridges$steerStubTicks = stubMin + this.getRandom().nextInt(stubMax - stubMin + 1);
                }
            }
        } else if (!this.isVehicle()
                && this.entityData.get(buildingbridges$IS_STEER_COOP)) {
            buildingbridges$steerCoopTicks = 0;
            buildingbridges$steerStubTicks = 0;
            this.entityData.set(buildingbridges$IS_STEER_COOP, false);
        }

        // Heart particles while in love mode.
        if (this.level() instanceof ServerLevel sl && this.isInLove() && this.tickCount % 10 == 0) {
            sl.sendParticles(ParticleTypes.HEART,
                this.getX() + (this.getRandom().nextDouble() - 0.5D) * this.getBbWidth(),
                this.getY() + this.getBbHeight() * 0.75D,
                this.getZ() + (this.getRandom().nextDouble() - 0.5D) * this.getBbWidth(),
                1, 0.0D, 0.0D, 0.0D, 0.0D);
        }

        // Recovery: if a food/honey item is stuck in MAINHAND with no active eat
        // animation and the bear isn't sitting, no goal owns that slot — clear it.
        // Runs every 5 ticks to catch the stuck state quickly without per-tick cost.
        // Skipped while fish-hunting: the bear is swimming a caught fish home (not sitting,
        // not yet eating) and that goal owns the MAINHAND until it beaches and eats.
        if (this.tickCount % 5 == 0) {
            com.starfish_studios.naturalist.common.entity.Bear natBearRef =
                (com.starfish_studios.naturalist.common.entity.Bear)(Object) this;
            if (!natBearRef.isEating() && !natBearRef.isSitting()
                    && !buildingbridges$feedingCub && !buildingbridges$fishHunting
                    && !this.isInWater()) {
                ItemStack mainHand = this.getItemBySlot(EquipmentSlot.MAINHAND);
                if (NaturalistBearDevourHoneyGoal.isHoneyItem(mainHand)
                        || NaturalistBearDevourHoneyGoal.isBearFood(mainHand)
                        || NaturalistBearDevourHoneyGoal.isBearBerry(mainHand)) {
                    this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                }
            }
        }

        // Weapon proximity temper raise (wild adults only, every 60 ticks, caps at 4 — not 5).
        // Tamed bears are excluded — they trust their owner regardless of what weapon is held.
        // Requires: survival/adventure player, weapon in MAIN HAND, and facing toward the bear
        // (dot product > 0 = within 90° forward arc). Prevents creative builders or players
        // facing away from the bear (mining, etc.) from accidentally raising temper.
        // Skipped on Peaceful: players with weapons don't provoke bears on that difficulty.
        // Shears count too — bears read them as a threat just like a sword or axe.
        if (!this.isBaby() && !buildingbridges$snIsTame
                && !buildingbridges$snIsLocked && this.tickCount % 60 == 0
                && this.level().getDifficulty() != Difficulty.PEACEFUL) {
            Player nearby = (buildingbridges$nearestPlayerCache != null
                    && buildingbridges$nearestPlayerCache.distanceToSqr(this) <= (double)(BearConfig.WEAPON_RAISE_RANGE.get() * BearConfig.WEAPON_RAISE_RANGE.get()))
                    ? buildingbridges$nearestPlayerCache : null;
            if (nearby != null && !nearby.isCreative() && !nearby.isSpectator()) {
                ItemStack heldStack = nearby.getMainHandItem();
                var weapon = heldStack.getItem();
                if (weapon instanceof SwordItem || weapon instanceof AxeItem || heldStack.is(Tags.Items.SHEARS)) {
                    Vec3 towardBear = this.position().subtract(nearby.position()).normalize();
                    if (nearby.getLookAngle().dot(towardBear) > 0) {
                        buildingbridges$modifyTemper(1);
                    }
                }
            }
        }

        // Merged % 40 block: level-4 tribute management + cub-proximity scan.
        // Both previously read isBaby() and TEMPER_LOCKED separately every 40 ticks —
        // combined here to perform those reads once and share them between both tasks.
        if (!this.isBaby() && this.tickCount % 40 == 0 && !buildingbridges$snIsLocked) {
            // Level-4 (Aggressive) tribute threshold: roll 6–10 on entry, reset on exit.
            // Uses snTemper (computed above) — valid for the current tick before any % 40 write.
            if (buildingbridges$snTemper == 4 && buildingbridges$griefThreshold == 0) {
                int tMin = BearConfig.TRIBUTE_MIN.get();
                int tMax = Math.max(tMin, BearConfig.TRIBUTE_MAX.get());
                buildingbridges$griefThreshold = tMin + this.getRandom().nextInt(tMax - tMin + 1);
                buildingbridges$griefSoothes   = 0;
            } else if (buildingbridges$snTemper != 4 && buildingbridges$griefThreshold > 0) {
                buildingbridges$griefThreshold = 0;
                buildingbridges$griefSoothes   = 0;
            }

            // Cub-proximity: wild adults passively rise to Protective (5, not locked) when a
            // cub is nearby. Drops back to Hostile (4) when no cub remains in range.
            // Enraged (locked) overrides this — proximity scan is skipped while locked.
            // Skipped on Peaceful: bears don't proactively escalate to Protective; they only
            // react if a player actually harms a cub (native hurtBy flow handles that).
            if (!buildingbridges$snIsTame && this.level().getDifficulty() != Difficulty.PEACEFUL) {
                boolean buildingbridges$nearCub = !this.level().getEntitiesOfClass(
                    com.starfish_studios.naturalist.common.entity.Bear.class,
                    this.getBoundingBox().inflate(16.0, 8.0, 16.0),
                    e -> e.isBaby() && e != (Object) this
                ).isEmpty();
                if (buildingbridges$nearCub) {
                    this.entityData.set(buildingbridges$TEMPER, 5);
                } else if (buildingbridges$snTemper == 5) {
                    this.entityData.set(buildingbridges$TEMPER, 4);
                }
            }
        }

        // Hunt cooldown — prevents repeated prey targeting right after a successful kill.
        // 6000 ticks (~5 min) gives bears a realistic satiation window between hunts.
        if (buildingbridges$huntCooldownTicks > 0) {
            buildingbridges$huntCooldownTicks--;
        }

        // Prey-kill detection: check every tick (not % 10) so the hunt cooldown is
        // established in the same tick as the kill.  Our TAIL inject runs after both
        // goalSelector and targetSelector (called inside serverAiStep), so the targeting
        // goal may have already picked a new prey this tick — we explicitly clear any
        // prey-type target here so GroundFoodGoal can scan for the kill's dropped loot
        // on the very next tick rather than chasing new prey while food sits untouched.
        if (buildingbridges$huntCooldownTicks == 0 && !this.isBaby()) {
            LivingEntity buildingbridges$lastHurt = this.getLastHurtMob();
            int buildingbridges$hurtTs = this.getLastHurtMobTimestamp();
            if (buildingbridges$lastHurt != null
                    && buildingbridges$lastHurt.isDeadOrDying()
                    && buildingbridges$hurtTs != buildingbridges$lastPreyKillTs) {
                EcosystemSpec buildingbridges$spec = EcosystemLoader.get(buildingbridges$BEAR_RL);
                if (buildingbridges$spec != null && buildingbridges$spec.isAnyPrey(buildingbridges$lastHurt.getType())) {
                    buildingbridges$huntCooldownTicks = BearConfig.HUNT_COOLDOWN_TICKS.get();
                    buildingbridges$lastPreyKillTs    = buildingbridges$hurtTs;
                    // Clear any prey-type target the goal selector set this same tick.
                    // Threat/defensive targets (pillagers, attackers) are preserved — only
                    // prey animals are cleared so the bear scavenges its kill first.
                    LivingEntity buildingbridges$newTarget = this.getTarget();
                    if (buildingbridges$newTarget != null
                            && buildingbridges$spec.isAnyPrey(buildingbridges$newTarget.getType())) {
                        this.setTarget(null);
                    }
                }
            }
        }

        // Tick down post-standoff damage protection (server-side only).
        if (!this.level().isClientSide() && buildingbridges$postStandoffProtectionTicks > 0) {
            buildingbridges$postStandoffProtectionTicks--;
        }

        // ── Grapple freeze (authoritative) ────────────────────────────────────────────────
        // Runs AFTER every goal tick, navigation tick, and look-control tick — making it the
        // final word on velocity and rotation for this entity this tick.
        //
        // Also zeroes the OPPONENT's horizontal velocity as belt-and-suspenders against the
        // cross-entity push-separation bug: vanilla pushEntities() (inside LivingEntity.aiStep(),
        // before the goal-selector tick) can deposit outward force in the opponent's deltaMovement.
        // The goal's grapple branch is the primary interception point; this TAIL inject is the
        // secondary catch for any path that bypasses the goal branch on a given tick.
        if (!this.level().isClientSide()
                && buildingbridges$standoffOpponent != null
                && buildingbridges$standoffOpponent.isAlive()
                && this.distanceToSqr(buildingbridges$standoffOpponent) < 6.25D) { // 2.5 blocks — matches GRAPPLE_DIST_SQ
            net.minecraft.world.phys.Vec3 buildingbridges$gv = this.getDeltaMovement();
            this.setDeltaMovement(0, buildingbridges$gv.y, 0);
            net.minecraft.world.phys.Vec3 buildingbridges$ov = buildingbridges$standoffOpponent.getDeltaMovement();
            buildingbridges$standoffOpponent.setDeltaMovement(0, buildingbridges$ov.y, 0);
            double buildingbridges$gdx = buildingbridges$standoffOpponent.getX() - this.getX();
            double buildingbridges$gdz = buildingbridges$standoffOpponent.getZ() - this.getZ();
            float buildingbridges$gy =
                (float)(Math.toDegrees(Math.atan2(-buildingbridges$gdx, buildingbridges$gdz)));
            this.setYRot(buildingbridges$gy);
            // Set BOTH current and previous-tick values so the renderer's lerp
            // lerp(yBodyRotO, yBodyRot, partialTick) == gYaw for all partialTick values —
            // no multi-frame sweep through wrong angles when the lock first applies.
            this.yBodyRot  = buildingbridges$gy;
            this.yBodyRotO = buildingbridges$gy;
            this.yHeadRot  = buildingbridges$gy;
        }

        // IS_STANDOFF is managed exclusively by NaturalistBearStandoffGoal.tick().
        // It is set true ONLY inside the GRAPPLE branch of the goal (goal actively running,
        // bears locked paws-to-paws) and cleared in CLOSING, FAR, and stop().
        // The old aiStep gate has been removed: it set IS_STANDOFF=true whenever
        // standoffOpponent was non-null and proximity+facing passed — including cases where
        // the bear's own goal hadn't started yet (e.g. accept-path canUse returned false).
        // That was the root cause of solo rearing.

        // Ground nav places path nodes ONE block above the water surface so the entity is
        // technically in air (isInWater() = false) while crossing water. We detect that case by
        // checking the feet block and the block below for fluid, then apply all water-surface
        // effects consistently whether the entity is in the water or hovering just above it.
        BlockPos buildingbridges$feetPos = this.blockPosition();
        boolean buildingbridges$overOrInWater = this.isInWater()
            || !this.level().getFluidState(buildingbridges$feetPos).isEmpty()
            || !this.level().getFluidState(buildingbridges$feetPos.below()).isEmpty();

        // Never sprint in or above water — the sprint flag drives the RUN animation and a
        // +30 % speed modifier; both look wrong while crossing water.
        if (buildingbridges$overOrInWater && this.isSprinting()) this.setSprinting(false);

        // Surface splashes: vanilla only splashes on the entry plunge, so a bear wading or
        // crossing water glides silently. Also catches the above-water path-node case.
        if (buildingbridges$overOrInWater && !this.isUnderWater() && this.tickCount % 3 == 0
                && BearConfig.ENABLE_WATER_SPLASHES.get()
                && this.level() instanceof ServerLevel buildingbridges$wsl) {
            Vec3 buildingbridges$vel = this.getDeltaMovement();
            double buildingbridges$hSq = buildingbridges$vel.x * buildingbridges$vel.x
                                       + buildingbridges$vel.z * buildingbridges$vel.z;
            if (buildingbridges$hSq > 0.0005D) {
                double buildingbridges$surfY = this.getY() + 0.05D;
                double buildingbridges$spread = this.getBbWidth() * 0.5D;
                int buildingbridges$count = 3 + (int) Math.min(10.0D, buildingbridges$hSq * 500.0D);
                buildingbridges$wsl.sendParticles(ParticleTypes.SPLASH,
                    this.getX(), buildingbridges$surfY, this.getZ(),
                    buildingbridges$count, buildingbridges$spread, 0.05D, buildingbridges$spread, 0.12D);
                buildingbridges$wsl.sendParticles(ParticleTypes.BUBBLE,
                    this.getX(), buildingbridges$surfY, this.getZ(),
                    Math.max(2, buildingbridges$count / 2),
                    buildingbridges$spread * 0.8D, 0.0D, buildingbridges$spread * 0.8D, 0.02D);
                if (this.tickCount % 7 == 0)
                    this.playSound(SoundEvents.GENERIC_SPLASH, 0.22F,
                        1.0F + this.getRandom().nextFloat() * 0.25F);
            }
        }

        // Water speed dampening: applied whenever the bear is at or above the water surface.
        // Above-surface (ground nav path node at water+1, isInWater()=false): vanilla travel()
        // water branch never fires here, so we apply drag (×0.70) to prevent the bear
        // from gliding across the surface at full land speed.
        // Properly in water (isInWater()=true): vanilla ×0.80 drag already fires in travel();
        // we stack light extra drag (×0.82, giving ×0.656 effective) so swimming speed is below
        // land speed while still allowing visible, natural-paced movement through water.
        // The !isUnderWater() guard protects the fish-hunt DIVE phase — the bear is fully
        // submerged there and swim nav controls velocity directly, so we must not interfere.
        if (buildingbridges$overOrInWater && !this.isUnderWater()) {
            Vec3 buildingbridges$wv = this.getDeltaMovement();
            if (buildingbridges$wv.x * buildingbridges$wv.x + buildingbridges$wv.z * buildingbridges$wv.z > 0.001D) {
                double buildingbridges$drag = this.isInWater() ? 0.82D : 0.70D;
                this.setDeltaMovement(buildingbridges$wv.multiply(buildingbridges$drag, 1.0D, buildingbridges$drag));
            }
        }

        // Post-water body shake — mirrors vanilla Wolf.isWet / aiStep / tick shake logic.
        // wasInWater latches true the moment the bear enters water and only clears when the
        // shake animation completes.  This lets the shake fire even if the bear exits water
        // while still pathfinding — it triggers the next tick the bear is on ground and idle.
        if (this.isInWater()) {
            buildingbridges$wasInWater = true;
            // Re-entered water mid-shake (e.g. SeekShoreGoal overshot the bank) — cancel.
            if (this.entityData.get(buildingbridges$IS_SHAKING)) {
                this.entityData.set(buildingbridges$IS_SHAKING, false);
                buildingbridges$shakeAnimSrv  = 0F;
                buildingbridges$shakeAnimOSrv = 0F;
            }
            // Water washes the honey coating off — clear IS_HONEYED on contact.
            if (buildingbridges$honeyedTicks > 0) {
                buildingbridges$honeyedTicks = 0;
                this.entityData.set(buildingbridges$IS_HONEYED, false);
            }
        } else if (buildingbridges$wasInWater
                && !this.entityData.get(buildingbridges$IS_SHAKING)
                && this.onGround()
                && !this.isPathFinding()
                && !this.isBaby()
                && !buildingbridges$fishHunting) {
            // Bear has left water and is standing still on solid ground — start the shake.
            this.entityData.set(buildingbridges$IS_SHAKING, true);
            buildingbridges$shakeAnimSrv  = 0F;
            buildingbridges$shakeAnimOSrv = 0F;
        }

        // Advance the server-side shake counter for particle timing and completion detection.
        // The client model drives its own smooth counter from IS_SHAKING + tickCount.
        if (this.entityData.get(buildingbridges$IS_SHAKING)
                && this.level() instanceof ServerLevel buildingbridges$wsl2) {
            buildingbridges$shakeAnimOSrv = buildingbridges$shakeAnimSrv;
            buildingbridges$shakeAnimSrv += 0.05F;

            if (buildingbridges$shakeAnimOSrv == 0F) {
                // First frame — play a splashing-water-off-fur sound.
                this.playSound(SoundEvents.GENERIC_SPLASH, 0.45F,
                    1.5F + this.getRandom().nextFloat() * 0.2F);
            }
            // Particle burst: envelope = sin curve peaking around the halfway point.
            if (buildingbridges$shakeAnimSrv > 0.4F) {
                float buildingbridges$env = Mth.sin(
                    (buildingbridges$shakeAnimSrv - 0.4F) * (float) Math.PI);
                int buildingbridges$pCount = Math.max(1, (int)(buildingbridges$env * 7F));
                float buildingbridges$spread = this.getBbWidth() * 0.45F;
                buildingbridges$wsl2.sendParticles(ParticleTypes.SPLASH,
                    this.getX(), this.getY() + this.getBbHeight() * 0.55D, this.getZ(),
                    buildingbridges$pCount,
                    buildingbridges$spread, 0.2D, buildingbridges$spread, 0.12D);
            }
            // Animation complete after 40 ticks (shakeAnimO reaches 2.0 on tick 41).
            if (buildingbridges$shakeAnimOSrv >= 2.0F) {
                buildingbridges$wasInWater    = false;
                buildingbridges$shakeAnimSrv  = 0F;
                buildingbridges$shakeAnimOSrv = 0F;
                this.entityData.set(buildingbridges$IS_SHAKING, false);
            }
        }
    }

    // ================================================================
    //  6b. Den API
    // ================================================================

    @Override
    public boolean buildingbridges$hasDen() {
        return buildingbridges$denPos != null;
    }

    @Override
    public BlockPos buildingbridges$getDenPos() {
        return buildingbridges$denPos;
    }

    @Override
    public void buildingbridges$setDenPos(BlockPos pos) {
        buildingbridges$denPos = pos;
        buildingbridges$homePos = pos; // den IS the home anchor
        int radius = this.isBaby() ? 20 : BearConfig.HOME_RADIUS.get();
        this.restrictTo(pos, radius);
    }

    @Unique
    private void buildingbridges$setHomePos(BlockPos pos) {
        buildingbridges$homePos = pos; // roamer / tamed home — does NOT set denPos
        int radius = this.isBaby() ? 20 : BearConfig.HOME_RADIUS.get();
        this.restrictTo(pos, radius);
    }

    @Override
    public void buildingbridges$clearDen() {
        buildingbridges$denPos = null;
        // Keep homePos — tamed / roaming bears retain their territory anchor.
        // Re-apply restrictTo so it survives the transition (clearRestriction is NOT called).
        if (buildingbridges$homePos != null) {
            int radius = BearConfig.HOME_RADIUS.get();
            this.restrictTo(buildingbridges$homePos, radius);
        } else {
            this.clearRestriction();
        }
    }

    @Override
    public boolean buildingbridges$hasHome() {
        return buildingbridges$homePos != null;
    }

    @Override
    public BlockPos buildingbridges$getHomePos() {
        return buildingbridges$homePos;
    }

    // ================================================================
    //  7. Taming: 1-in-3 roll, single attempt
    // ================================================================

    // Blocks breeding for temper 3+ adults and for cubs (they grow instead).
    // Intercepts every path that calls setInLove — Naturalist's own goals included.
    @Override
    public void setInLove(Player player) {
        if (this.isBaby() || this.buildingbridges$getTemper() > 2) return;
        super.setInLove(player);
    }

    @Override
    public void buildingbridges$attemptTame(Player tamer) {
        if (this.level().isClientSide() || this.buildingbridges$isTame() || tamer == null) return;
        if (!BearConfig.ALLOW_ADULT_TAMING.get() && !this.isBaby()) {
            buildingbridges$sendParticles(ParticleTypes.SMOKE, 4);
            return;
        }
        // Adults with temper 3+ are too aggressive to be tamed.
        // Cubs always bypass this — they have no temper and are always tameable.
        if (!this.isBaby() && this.buildingbridges$getTemper() > 2) {
            buildingbridges$sendParticles(ParticleTypes.SMOKE, 4);
            if (tamer instanceof ServerPlayer sp)
                sp.displayClientMessage(Component.literal("The bear is too aggressive to be tamed..."), true);
            return;
        }
        if (this.getRandom().nextInt(BearConfig.TAMING_CHANCE.get()) != 0) {
            buildingbridges$sendParticles(ParticleTypes.SMOKE, 3);
            if (tamer instanceof ServerPlayer sp)
                sp.displayClientMessage(Component.literal("The bear stays wary..."), true);
            return;
        }
        this.entityData.set(buildingbridges$OWNER,       Optional.of(tamer.getUUID()));
        this.entityData.set(buildingbridges$IS_TAME,     true);
        this.entityData.set(buildingbridges$ORDERED_SIT, false);
        // Clamp temper to tamed range [1,3] and clear any permanent rage lock.
        int currentTemper = this.entityData.get(buildingbridges$TEMPER);
        if (currentTemper > 3) this.entityData.set(buildingbridges$TEMPER, 3);
        this.entityData.set(buildingbridges$TEMPER_LOCKED, false);
        // Tamed bears lose their den and dominance — they live with their owner now.
        buildingbridges$clearDen();
        buildingbridges$dominant = false;
        if (tamer instanceof ServerPlayer sp)
            CriteriaTriggers.TAME_ANIMAL.trigger(sp, (Animal)(Object) this);
        buildingbridges$sendParticles(ParticleTypes.HEART, 7);
        tamer.displayClientMessage(
            Component.literal("Bear tamed! Right-click to ride, sneak+right-click to sit."), true);
    }

    // ================================================================
    //  8. Passenger control — owner only
    // ================================================================

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty()
            && passenger instanceof Player player
            && this.buildingbridges$isTame()
            && player.getUUID().equals(this.buildingbridges$getOwnerUUID())
            && this.buildingbridges$getTemper() <= 2; // temper 3 rejects riding
    }

    // Report the riding player as the controlling passenger so the client locks
    // camera/input to the bear and the server receives zza/xxa correctly.
    //
    // This is a plain @Override merge, NOT an @Inject: Bear does not declare
    // getControllingPassenger() itself (it inherits Entity's null-returning
    // version), and Mixin 0.8.5 cannot @Inject into an inherited method — doing
    // so throws "could not find any targets matching 'getControllingPassenger'".
    // Merging an override gives Bear its own declaration. Returning null when not
    // ridden matches Entity's default behaviour exactly.
    @Override
    public LivingEntity getControllingPassenger() {
        Entity rider = this.getFirstPassenger();
        if (rider instanceof Player player && this.buildingbridges$isTame()) {
            // Temper 1: full WASD control at all times.
            // Temper 2: semi-controllable — IS_STEER_COOP oscillates between cooperative
            //           and stubborn windows (server-driven, synced to client).
            int temper = this.buildingbridges$getTemper();
            if (temper == 1) return player;
            if (temper == 2 && this.entityData.get(buildingbridges$IS_STEER_COOP)) return player;
        }
        return null;
    }

    // Vehicle movement — mirrors vanilla Pig.travel() so the client can apply
    // keyboard input to the bear. In 1.20.1, vehicle movement is client-authoritative:
    // the client calls travel() when isControlledByLocalInstance() is true (which it
    // is, because getControllingPassenger() returns the local player), then sends the
    // vehicle's position to the server via ServerboundMoveVehiclePacket. Without this
    // override, the bear's own AI zza/xxa (always 0 while ridden) are used instead.
    @Override
    public void travel(Vec3 travelVector) {
        LivingEntity passenger = this.getControllingPassenger();
        if (this.isVehicle() && passenger != null) {
            this.setYRot(passenger.getYRot());
            this.yRotO = this.getYRot();
            this.setXRot(passenger.getXRot() * 0.5F);
            this.setRot(this.getYRot(), this.getXRot());
            this.yBodyRot = this.getYRot();
            this.yHeadRot = this.yBodyRot;

            // Input scaling matches Alex's Mobs Grizzly Bear: strafe ×0.25, forward ×0.5.
            // Both species share MOVEMENT_SPEED=0.25 as the base attribute.
            float strafe  = passenger.xxa * 0.25F;
            float forward = passenger.zza * 0.5F;
            if (forward <= 0.0F) forward *= 0.5F; // backward = zza × 0.25 total

            this.setSpeed((float) this.getAttributeValue(Attributes.MOVEMENT_SPEED));
            super.travel(new Vec3(strafe, travelVector.y, forward));
        } else {
            // In water during a hunt the SmoothSwimmingMoveControl drives movement through the
            // normal water-physics path here — no manual velocity override needed.
            super.travel(travelVector);
        }
    }

    // ================================================================
    //  8b. Breath capacity — long-diving swimmer
    // ================================================================

    // Bears are strong divers: give them twice the player's 300-tick air supply (600 ticks /
    // 30 s) so the fish-hunt goal has a generous breath window before it must surface. Plain
    // @Override merge — Bear inherits getMaxAirSupply() from Entity and doesn't declare its own.
    @Override
    public int getMaxAirSupply() {
        return 600;
    }

    // ================================================================
    //  9. Owner damage immunity
    // ================================================================

    // Plain @Override merge — Bear inherits doHurtTarget() from Mob and does not declare its own,
    // so Mixin 0.8.5 cannot @Inject into it. Merging gives Bear its own declaration.
    //
    // The aiStep safety-net (setTarget → null) runs after the attack goal has already called
    // doHurtTarget(), so it cannot prevent the damage from landing. Intercepting here guarantees
    // no damage reaches the owner regardless of which goal set the target.
    //
    // The cub-protect window (owner struck a cub) is the ONE deliberate exception: while
    // cubProtectTicks > 0, super.doHurtTarget() is allowed through normally.
    @Override
    public boolean doHurtTarget(Entity target) {
        if (this.entityData.get(buildingbridges$IS_TAME) && target instanceof Player player) {
            UUID buildingbridges$ownerUUID = this.entityData.get(buildingbridges$OWNER).orElse(null);
            if (buildingbridges$ownerUUID != null
                    && buildingbridges$ownerUUID.equals(player.getUUID())
                    && buildingbridges$cubProtectTicks <= 0) {
                this.setTarget(null);
                return false;
            }
        }
        return super.doHurtTarget(target);
    }

    // ================================================================
    //  10. Grab animation hook
    // ================================================================

    // ── Movement animation — suppress locomotion at water surface ─────────────────────────

    /**
     * At the water surface, only suppress animation when the bear is completely still.
     * When moving, walk cycles look like paddling and are far better than the
     * "sliding on ice" look that PlayState.STOP produces while the bear is in motion.
     */
    @Inject(
        method = "predicate(Lsoftware/bernie/geckolib/core/animation/AnimationState;)Lsoftware/bernie/geckolib/core/object/PlayState;",
        at = @At("HEAD"), cancellable = true, remap = false
    )
    private <E extends com.starfish_studios.naturalist.common.entity.Bear> void buildingbridges$suppressSurfaceAnim(
            software.bernie.geckolib.core.animation.AnimationState<E> state,
            CallbackInfoReturnable<software.bernie.geckolib.core.object.PlayState> cir) {
        if (this.isInWater() && !this.isUnderWater()) {
            net.minecraft.world.phys.Vec3 vel = this.getDeltaMovement();
            if (vel.x * vel.x + vel.z * vel.z <= 0.0005D) {
                // Truly stationary at the surface — idle frame looks right, no slide.
                state.getController().forceAnimationReset();
                cir.setReturnValue(software.bernie.geckolib.core.object.PlayState.STOP);
            }
            // Moving → fall through to Naturalist's predicate (plays walk, looks like paddling)
        }
    }

    @Inject(method = "attackPredicate", at = @At("HEAD"), cancellable = true, remap = false)
    private <E extends com.starfish_studios.naturalist.common.entity.Bear> void buildingbridges$grabAnim(
            software.bernie.geckolib.core.animation.AnimationState<E> state,
            CallbackInfoReturnable<software.bernie.geckolib.core.object.PlayState> cir) {
        if (this.buildingbridges$isGrabbing()) {
            state.getController().setAnimation(
                software.bernie.geckolib.core.animation.RawAnimation.begin()
                    .thenPlay("animation.sf_nba.bear.attack")
            );
            cir.setReturnValue(software.bernie.geckolib.core.object.PlayState.CONTINUE);
        }
    }

    // ================================================================
    //  11. IBearTameCompanion implementation
    // ================================================================

    @Override public boolean buildingbridges$isTame()          { return this.entityData.get(buildingbridges$IS_TAME); }
    @Override public boolean buildingbridges$isOrderedToSit()  { return this.entityData.get(buildingbridges$ORDERED_SIT); }
    @Override public UUID    buildingbridges$getOwnerUUID()    { return this.entityData.get(buildingbridges$OWNER).orElse(null); }
    @Override public void    buildingbridges$setOrderedToSit(boolean sit) { this.entityData.set(buildingbridges$ORDERED_SIT, sit); }
    @Override public boolean buildingbridges$isHoneyed()       { return this.entityData.get(buildingbridges$IS_HONEYED); }
    @Override public boolean buildingbridges$isGrabbing()      { return this.entityData.get(buildingbridges$IS_GRABBING); }
    @Override public boolean buildingbridges$isTemperLocked()  { return this.entityData.get(buildingbridges$TEMPER_LOCKED); }

    @Override
    public int buildingbridges$getTemper() {
        if (this.isBaby()) return 1; // cubs have no temper; return gentlest value so no gated behaviour fires
        int t = this.entityData.get(buildingbridges$TEMPER);
        return t == 0 ? 1 : t;
    }

    @Override
    public void buildingbridges$setTemper(int temper) {
        if (this.isBaby()) return;
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED)) return;
        int max = this.entityData.get(buildingbridges$IS_TAME) ? 3 : 5;
        this.entityData.set(buildingbridges$TEMPER, Math.max(1, Math.min(max, temper)));
    }

    @Override
    public void buildingbridges$modifyTemper(int delta) {
        if (this.isBaby()) return;
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED)) return;
        // Bee stings never raise temper — the bear accepts the risk when raiding a hive.
        // 20-tick recency window so a stale bee-hurt record from earlier doesn't suppress
        // unrelated raises (e.g. weapon proximity a minute after the raid).
        if (delta > 0
                && this.getLastHurtByMob() instanceof Bee
                && this.getLastHurtByMobTimestamp() > this.tickCount - 20) return;
        int current = this.entityData.get(buildingbridges$TEMPER);
        if (current == 0) return;
        // Temper 5 (Protective or Enraged) is immune to incremental modifiers — honey, weapons,
        // and berries cannot shift it. The max=4 clamp would silently reduce 5→4, which is wrong.
        if (current >= 5) return;
        // Level 4 (Aggressive) requires tribute (honeyTribute) to soften — individual honey/berry
        // items cannot directly reduce it. Positive modifiers (weapon anger) still work.
        if (current == 4 && delta < 0) return;
        // Tamed: cap 3. Wild: cap 4 via incremental modifiers — temper 5 is cub-only.
        int max = this.entityData.get(buildingbridges$IS_TAME) ? 3 : 4;
        int next = Math.max(1, Math.min(max, current + delta));
        if (next != current) this.entityData.set(buildingbridges$TEMPER, next);
    }

    @Override
    public void buildingbridges$lockTemper() {
        if (this.isBaby()) return;
        if (this.entityData.get(buildingbridges$IS_TAME)) {
            // Tamed bears spike to 3 (their max) but never get permanently locked.
            this.entityData.set(buildingbridges$TEMPER, 3);
        } else {
            this.entityData.set(buildingbridges$TEMPER,        5);
            this.entityData.set(buildingbridges$TEMPER_LOCKED, true);
            // Start 3-in-game-day grief window. Enraged ends automatically when the timer
            // expires — no tribute required. Any further cub death resets this by calling
            // lockTemper() again, which overwrites griefTicks with 72000.
            buildingbridges$griefTicks     = BearConfig.ENRAGED_DURATION_TICKS.get();
            buildingbridges$griefSoothes   = 0;
            buildingbridges$griefThreshold = 0;
        }
    }

    @Override
    public void buildingbridges$setCubProtective() {
        if (this.isBaby()) return;
        // Only applies to wild bears — tamed bears are capped at 3.
        if (this.entityData.get(buildingbridges$IS_TAME)) return;
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED)) return;
        this.entityData.set(buildingbridges$TEMPER, 5);
    }

    @Override
    public void buildingbridges$triggerHoneyed() {
        if (this.level().isClientSide()) return;
        // Toggle false→true so SynchedEntityData always marks dirty even if already true.
        this.entityData.set(buildingbridges$IS_HONEYED, false);
        this.entityData.set(buildingbridges$IS_HONEYED, true);
        buildingbridges$honeyedTicks = BearConfig.HONEYED_DURATION_TICKS.get();
        // Brief happy-villager burst — bear enjoying the honey.
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                this.getX(), this.getY() + this.getBbHeight() * 0.8D, this.getZ(),
                5, 0.4D, 0.4D, 0.4D, 0.02D);
        }
    }

    @Override
    public void buildingbridges$primeHoneyed() {
        if (this.level().isClientSide()) return;
        // Only prime if not already honeyed — the full triggerHoneyed() called on eat completion
        // will refresh the countdown then. Avoids re-triggering the dirty-toggle on every approach.
        if (this.entityData.get(buildingbridges$IS_HONEYED)) return;
        this.entityData.set(buildingbridges$IS_HONEYED, true);
        buildingbridges$honeyedTicks = BearConfig.HONEYED_DURATION_TICKS.get();
    }

    @Override
    public void buildingbridges$startCubProtect() {
        buildingbridges$cubProtectTicks = 200; // ~10 s; ownership is never cleared
    }

    @Override public boolean buildingbridges$isBerried() { return this.entityData.get(buildingbridges$IS_BERRIED); }

    @Override
    public void buildingbridges$triggerBerried() {
        if (this.level().isClientSide()) return;
        this.entityData.set(buildingbridges$IS_BERRIED, false);
        this.entityData.set(buildingbridges$IS_BERRIED, true);
        // Cubs have no temper to mesmerize — visual stain lasts 240 ticks (same as their honey overlay).
        // Adults use the full 2000-tick behavioral window.
        buildingbridges$berriedTicks = this.isBaby() ? 240 : BearConfig.BERRIED_DURATION_TICKS.get();
    }

    @Override
    public void buildingbridges$setGrabbing(boolean grab) {
        this.entityData.set(buildingbridges$IS_GRABBING, grab);
        if (grab) buildingbridges$grabAnimTicks = 8;
    }

    @Override public boolean buildingbridges$isRaiding()  { return this.entityData.get(buildingbridges$IS_RAIDING); }
    @Override public int buildingbridges$getHuntCooldown() { return buildingbridges$huntCooldownTicks; }

    @Override public boolean buildingbridges$isForagingBreakoff() { return buildingbridges$forageBreakoffTicks > 0; }
    @Override public boolean buildingbridges$isWakeLocked() { return buildingbridges$wakeLockTicks > 0; }
    @Override public void buildingbridges$setWakeLock(int ticks) {
        if (ticks > buildingbridges$wakeLockTicks) buildingbridges$wakeLockTicks = ticks;
    }

    @Override
    public void buildingbridges$setRaiding(boolean raiding) {
        // SynchedEntityData.set is dirty-checked, so calling this every tick is cheap.
        this.entityData.set(buildingbridges$IS_RAIDING, raiding);
    }

    @Override public boolean buildingbridges$isFeedingCub() { return buildingbridges$feedingCub; }
    @Override public void buildingbridges$setFeedingCub(boolean feeding) { buildingbridges$feedingCub = feeding; }

    @Override public boolean buildingbridges$isFishHunting() { return buildingbridges$fishHunting; }
    @Override public void buildingbridges$setFishHunting(boolean hunting) { buildingbridges$fishHunting = hunting; }
    @Override public boolean buildingbridges$isDiving() { return buildingbridges$diving; }
    @Override public void buildingbridges$setDiving(boolean diving) { buildingbridges$diving = diving; }
    @Override public boolean buildingbridges$isApproachingFish() { return buildingbridges$approachingFish; }
    @Override public void buildingbridges$setApproachingFish(boolean v) { buildingbridges$approachingFish = v; }
    @Override public boolean buildingbridges$hasDominance() { return buildingbridges$dominant; }
    @Override public void buildingbridges$setDominance(boolean dominant) { buildingbridges$dominant = dominant; }
    @Override public int  buildingbridges$getPostStandoffProtectionTicks() { return buildingbridges$postStandoffProtectionTicks; }
    @Override public void buildingbridges$startPostStandoffProtection(int ticks) {
        if (ticks > buildingbridges$postStandoffProtectionTicks) buildingbridges$postStandoffProtectionTicks = ticks;
    }

    @Override
    public void buildingbridges$setSwimmingMode(boolean swim) {
        if (buildingbridges$waterNav == null) {
            // Lazy init — capture the original ground pair, build the water pair once.
            buildingbridges$groundNav     = this.navigation;
            buildingbridges$groundControl = this.moveControl;
            Mob buildingbridges$self      = (Mob) (Object) this;
            buildingbridges$waterNav      = new WaterBoundPathNavigation(buildingbridges$self, this.level());
            // maxTurnX 85 → can pitch steeply to dive straight down to a fish below.
            // floatOnSurface=false: the control must NOT add its own upward push — the FloatGoal
            // handles surfacing when not diving.  With floatOnSurface=true the control fights the
            // downward dive path and also causes aggressive bobbing on the surface.
            buildingbridges$swimControl   = new SmoothSwimmingMoveControl(buildingbridges$self, 85, 12, 0.85F, 0.85F, false);
        }
        if (swim == buildingbridges$swimModeActive) return;
        buildingbridges$swimModeActive = swim;
        if (swim) {
            this.navigation  = buildingbridges$waterNav;
            this.moveControl = buildingbridges$swimControl;
        } else {
            this.navigation  = buildingbridges$groundNav;
            this.moveControl = buildingbridges$groundControl;
        }
    }
    @Override public void buildingbridges$markHunted()      { buildingbridges$huntCooldownTicks = BearConfig.HUNT_COOLDOWN_TICKS.get(); }
    @Override public void buildingbridges$markFailedHunt()  { buildingbridges$huntCooldownTicks = Math.max(buildingbridges$huntCooldownTicks, BearConfig.HUNT_COOLDOWN_TICKS.get() / 3); }

    @Override
    public void buildingbridges$spitOut(ItemStack stack) {
        if (stack == null || stack.isEmpty() || this.level().isClientSide()) return;
        // Mirror native Bear.hurt()'s spit: eject the stack at mouth height in the look direction
        // with an 80-tick pickup delay (thrower = this bear) and the BEAR_SPIT sound, so a
        // deliberate catch-drop looks like the bear spitting the fish out rather than a plain
        // spawnAtLocation at its feet.
        net.minecraft.world.phys.Vec3 look = this.getLookAngle();
        net.minecraft.world.entity.item.ItemEntity drop =
            new net.minecraft.world.entity.item.ItemEntity(this.level(),
                this.getX() + look.x, this.getY() + 1.0D, this.getZ() + look.z, stack.copy());
        drop.setPickUpDelay(80);
        drop.setThrower(this.getUUID());
        this.playSound(
            com.starfish_studios.naturalist.core.registry.NaturalistSoundEvents.BEAR_SPIT.get(),
            1.0F, 1.0F);
        this.level().addFreshEntity(drop);
    }

    @Override
    public void buildingbridges$forceTemper(int level) {
        if (this.isBaby()) return;
        int clamped = Math.max(1, Math.min(5, level));
        // Unconditionally clear the grief lock and its timer so normal temper logic resumes.
        // Setting to 5 produces Protective (unlocked); callers cannot force Enraged (locked 5)
        // through this path — that state is reserved for the organic cub-death mechanic.
        this.entityData.set(buildingbridges$TEMPER_LOCKED, false);
        buildingbridges$griefTicks     = 0;
        buildingbridges$griefSoothes   = 0;
        buildingbridges$griefThreshold = 0;
        this.entityData.set(buildingbridges$TEMPER, clamped);
    }

    @Override
    public boolean buildingbridges$isMountedAttackReady() {
        return buildingbridges$mountedAttackCooldown <= 0;
    }

    @Override
    public void buildingbridges$performMountedAttack(Entity target) {
        if (this.level().isClientSide()) return;
        if (buildingbridges$mountedAttackCooldown > 0) return;
        // Apply the bear's full melee damage + native knockback via doHurtTarget().
        // Our doHurtTarget() override already prevents the bear from hitting its owner.
        boolean hit = this.doHurtTarget(target);
        if (hit && target instanceof LivingEntity le) {
            // Extra knockback — a mounted swipe should feel heavier than a standard melee.
            // Pushes target away from the bear's facing direction (same axis as the swing).
            le.knockback(1.0,
                Math.sin(this.getYRot() * (float) (Math.PI / 180.0)),
                -Math.cos(this.getYRot() * (float) (Math.PI / 180.0)));
        }
        // Grab animation — plays "animation.sf_nba.bear.attack" for 8 ticks via attackPredicate.
        this.buildingbridges$setGrabbing(true);
        buildingbridges$mountedAttackCooldown = BearConfig.MOUNTED_ATTACK_COOLDOWN_TICKS.get();
    }

    @Override
    public float buildingbridges$getBoldness() {
        if (buildingbridges$boldness < 0f) {
            buildingbridges$boldness =
                (float)((this.getUUID().getLeastSignificantBits() & 0xFFFFL) / 65535.0);
        }
        return buildingbridges$boldness;
    }

    @Override
    public void buildingbridges$honeyTribute() {
        // Enraged (locked) bears are on a time-based unlock — tribute does nothing here.
        if (this.entityData.get(buildingbridges$TEMPER_LOCKED)) return;
        // Only Aggressive (level 4) wild bears can be soothed via tribute.
        if (buildingbridges$getTemper() != 4) return;
        if (buildingbridges$griefThreshold <= 0) return; // threshold not yet rolled (next % 40 tick will set it)
        buildingbridges$griefSoothes++;
        if (buildingbridges$griefSoothes >= buildingbridges$griefThreshold) {
            // Tribute complete — bear softens from Aggressive (4) to Wary (3).
            buildingbridges$griefSoothes   = 0;
            buildingbridges$griefThreshold = 0;
            this.entityData.set(buildingbridges$TEMPER, 3);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    this.getX(), this.getY() + this.getBbHeight() * 0.8D, this.getZ(),
                    6, 0.6D, 0.6D, 0.6D, 0.02D);
            }
        }
    }

    @Override
    public void buildingbridges$washClean() {
        if (this.level().isClientSide()) return;
        buildingbridges$honeyedTicks = 0;
        buildingbridges$berriedTicks = 0;
        this.entityData.set(buildingbridges$IS_HONEYED, false);
        this.entityData.set(buildingbridges$IS_BERRIED, false);
    }

    @Override
    public void buildingbridges$markWildHoney() {
        // 6000 ticks = vanilla item despawn time. If the bear eats the honey at all, it's within this window.
        buildingbridges$wildHoneyPendingTicks = 6000;
    }

    @Override
    public boolean buildingbridges$isWildHoneyPending() {
        return buildingbridges$wildHoneyPendingTicks > 0;
    }

    @Override
    public void buildingbridges$clearWildHoney() {
        buildingbridges$wildHoneyPendingTicks = 0;
    }

    @Override
    public boolean buildingbridges$isStandoff() {
        return this.entityData.get(buildingbridges$IS_STANDOFF);
    }

    @Override
    public boolean buildingbridges$isShaking() {
        return this.entityData.get(buildingbridges$IS_SHAKING);
    }

    @Override
    public void buildingbridges$setStandoff(boolean standoff) {
        this.entityData.set(buildingbridges$IS_STANDOFF, standoff);
    }

    @Override
    public void buildingbridges$setStandoffOpponent(net.minecraft.world.entity.LivingEntity opponent) {
        this.buildingbridges$standoffOpponent =
            (com.starfish_studios.naturalist.common.entity.Bear) opponent;
        // Clearing the pairing always kills the animation immediately — no proximity check needed.
        if (opponent == null) {
            this.entityData.set(buildingbridges$IS_STANDOFF, false);
        }
    }

    @Override
    public boolean buildingbridges$hasStandoffPartner() {
        return this.buildingbridges$standoffOpponent != null
            && this.buildingbridges$standoffOpponent.isAlive();
    }

    @Override
    public net.minecraft.world.entity.LivingEntity buildingbridges$getStandoffPartner() {
        return this.buildingbridges$standoffOpponent;
    }

    @Unique
    private void buildingbridges$sendParticles(SimpleParticleType particle, int count) {
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(particle,
                this.getX(), this.getY() + this.getBbHeight() * 0.8D, this.getZ(),
                count, 0.5D, 0.5D, 0.5D, 0.02D);
        }
    }
}
