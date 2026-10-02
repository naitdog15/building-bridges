package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * Aquatic hunting goal for adult Naturalist Bears.
 *
 * <h3>Phase sequence</h3>
 * <ol>
 *   <li><b>APPROACH</b>: Bear floats at the water surface (isApproachingFish=true lets
 *       FloatGoal fire in open water) and navigates horizontally to a position directly
 *       above the fish target.  No diving yet.</li>
 *   <li><b>DIVE</b>: Bear is above the fish.  isDiving=true suppresses FloatGoal.
 *       Direct blended-velocity control pulls the bear down to the fish in 3D.</li>
 *   <li><b>CATCH</b>: Brief grab animation; fish is discarded and a food item is
 *       placed in MAINHAND.</li>
 *   <li><b>RETRIEVE_ITEM</b>: Fallback when the fish dies before the bear grabs it.
 *       Scans for the dropped item entity and dives/floats to collect it.  If none,
 *       looks for an alternate live fish (→ APPROACH) or surfaces empty-handed.</li>
 *   <li><b>SURFACE</b>: Direct upward velocity brings the bear (and its catch) to the
 *       water surface.  Transitions to RETURN once no longer submerged.</li>
 *   <li><b>RETURN</b>: Ground nav paddles back to the recorded water-entry shore point.</li>
 *   <li><b>EAT</b>: Bear sits and eats on dry land; goal then stops.</li>
 * </ol>
 *
 * <h3>Why direct velocity instead of swim nav</h3>
 * {@code WaterBoundPathNavigation} + {@code SmoothSwimmingMoveControl} are unreliable for
 * land mobs: {@code SmoothSwimmingMoveControl}'s downward force only engages while
 * {@code isUnderWater()} is true, but the bear can't get underwater without first
 * overcoming surface buoyancy — chicken-and-egg deadlock that leaves the bear hovering.
 * Direct delta-movement control always works: compute the 3D direction to the target each
 * tick, apply a blended impulse (retain 80% existing + add impulse), naturally arcs the
 * bear down into the water and back up to shore.
 */
public class NaturalistBearFishHuntGoal extends Goal {

    private enum Phase { APPROACH, DIVE, CATCH, RETRIEVE_ITEM, SURFACE, RETURN, EAT }

    // ── Scan / commitment ──────────────────────────────────────────────────────────────────
    private static final int    SCAN_INTERVAL           = 15;
    // Commit probability is read from BearConfig.FISH_COMMIT_PERCENT (default 25).
    private static final double REJECTED_MOVE_SQ        = 16.0D; // 4-block move-away

    // ── Approach (surface float to above fish) ─────────────────────────────────────────────
    private static final int    APPROACH_TIMEOUT        = 200;   // ticks; ~10 s
    private static final int    APPROACH_REPATH         = 15;    // re-issue nav every N ticks
    /** Horizontal distance² (blocks) at which the bear is considered "above" the fish. */
    private static final double APPROACH_OVER_RADIUS_SQ = 4.0D; // 2-block radius
    /** Fish Y ≥ surfaceY - this → shallow enough to attack without a full deep dive. */
    private static final double SHALLOW_FISH_DEPTH      = 2.0D;

    // ── Dive / underwater swim ─────────────────────────────────────────────────────────────
    private static final int    LIVE_FISH_TIMEOUT       = 300;   // ticks; ~15 s
    private static final int    AIR_RECOVERY_TICKS      = 200;
    private static final int    MAX_DROWN_HITS          = 3;
    /**
     * Per-tick velocity impulse toward the fish.  Blended formula (80% existing + impulse)
     * yields steady-state ≈ DIVE_IMPULSE / (1 − 0.8) = 5× impulse ≈ 0.40 blocks/tick max
     * but in practice ≈ 0.20–0.25 b/t against water drag, giving a deliberate "hunting swim"
     * pace rather than a torpedo.
     */
    private static final double DIVE_IMPULSE            = 0.12D;
    private static final double SURFACE_IMPULSE         = 0.10D;
    private static final int    REPATH_INTERVAL         = 10;

    // ── Catch ──────────────────────────────────────────────────────────────────────────────
    private static final double CATCH_DIST_SQ     = 4.0D;   // 2-block trigger
    private static final double PICKUP_DIST_SQ    = 6.25D;  // 2.5-block grab radius
    private static final int    GRAB_TICKS        = 6;

    // ── Return / eat ───────────────────────────────────────────────────────────────────────
    private static final int    SURFACE_TIMEOUT         = 200;   // ticks; safety cap for SURFACE phase
    private static final int    SURFACE_RETRY_INTERVAL  = 40;    // ticks; re-check overhead blockage in SURFACE
    private static final int    SURFACE_SCAN_R          = 6;     // block radius for clear-column scan
    private static final int    RETURN_TIMEOUT          = 400;
    private static final int    RETURN_TOTAL_TIMEOUT    = 1200;  // cumulative in-water ticks before giving up (covers RETURN↔EAT bounce loop)
    private static final int    RETURN_NAV_STUCK_LIMIT  = 5;     // consecutive nav-fail cycles before re-scanning shore
    private static final int    CHEW_TICKS        = 38;
    private static final int    LAND_CONFIRM_TICKS= 5;
    private static final int    LAND_SCAN_R       = 24;

    private final PathfinderMob bear;
    private final com.starfish_studios.naturalist.common.entity.Bear natBear;
    private final IBearTameCompanion tame;
    private final ResourceLocation bearTypeId;

    private int          scanCooldown;
    private BlockPos     rejectedShorePos;
    private LivingEntity fish;
    private ItemEntity   fishItemTarget;
    private Phase        phase;
    private int          phaseTicks;
    /** Recorded shore/entry point.  Set once when the bear enters water (or at start if
     *  already in water).  RETURN navigates back here so the bear eats at its entry point. */
    private BlockPos     shorePos;
    /** Alternate surface exit when the column above the bear is blocked by overhanging blocks. */
    private BlockPos     surfaceTarget    = null;
    /** Consecutive nav-done-immediately cycles in RETURN before we re-scan for a new shorePos. */
    private int          returnNavStuckTicks = 0;
    /** Cumulative ticks spent in water across RETURN↔EAT bounces — prevents infinite stuck loops. */
    private int          returnTotalTicks = 0;
    /** True after the first tick the bear enters water during APPROACH — prevents repeated re-scan. */
    private boolean      enteredWater;
    /** True when a live-fish hunt was actually attempted (Priority 2 path).  Drives failed-hunt cooldown. */
    private boolean      huntAttempted;
    private ItemStack    caughtStack  = ItemStack.EMPTY;
    private int          chewTicks;
    private float        lastHealth;
    private int          drownHits;
    private int          landTicks;
    private int          lastHurtTs   = -1;

    public NaturalistBearFishHuntGoal(PathfinderMob bear) {
        this.bear       = bear;
        this.natBear    = (com.starfish_studios.naturalist.common.entity.Bear) bear;
        this.tame       = (IBearTameCompanion) bear;
        this.bearTypeId = ForgeRegistries.ENTITY_TYPES.getKey(bear.getType());
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ── Selection ────────────────────────────────────────────────────────────────────────────

    @Override
    public boolean canUse() {
        if (!BearConfig.ENABLE_WATER_HUNTING.get()) return false;
        if (bear.isBaby()) return false;
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return false;
        if (natBear.isEating() || natBear.isSleeping()) return false;
        if (!(bear.level() instanceof ServerLevel)) return false;

        // Priority 0: food already in MAINHAND while in water — must reach shore to eat.
        // Bypasses scan throttle and hunt cooldown; returning is always urgent.
        if (bear.isInWater() && isFoodItem(bear.getMainHandItem())) {
            fish = null;
            fishItemTarget = null;
            return true;
        }

        if (scanCooldown-- > 0) return false;
        scanCooldown = SCAN_INTERVAL;

        // Priority 1: dropped food/fish item in water — free payoff, no dive needed.
        // NOT gated by hunt cooldown: retrieving a loose item is opportunistic scavenging,
        // not active hunting.  The cooldown only blocks live-fish pursuit (priority 2) below.
        ItemEntity nearItem = findNearbyFoodItem();
        if (nearItem != null) {
            fishItemTarget = nearItem;
            fish = null;
            return true;
        }

        // Hunt cooldown prevents immediate re-targeting after a kill.  Only blocks live-fish
        // dives — item retrieval above is always allowed so kills near water aren't wasted.
        if (tame.buildingbridges$getHuntCooldown() > 0) return false;

        // Honey on dry ground is a stronger craving than fish — don't start a live-fish hunt
        // while honey is available nearby (let DevourHoneyGoal win the MOVE flag instead).
        if (NaturalistBearDevourHoneyGoal.hasHoneyNearby(bear)) return false;

        // Priority 2: live fish — commitment roll + location memory.
        EcosystemSpec spec = bearTypeId != null ? EcosystemLoader.get(bearTypeId) : null;
        if (spec == null || spec.hasNoWaterPrey()) return false;

        if (rejectedShorePos != null) {
            double dx = rejectedShorePos.getX() + 0.5 - bear.getX();
            double dy = rejectedShorePos.getY()       - bear.getY();
            double dz = rejectedShorePos.getZ() + 0.5 - bear.getZ();
            if (dx*dx + dy*dy + dz*dz < REJECTED_MOVE_SQ) return false;
            rejectedShorePos = null;
        }

        LivingEntity target = bear.getTarget();
        if (target != null && !(target.isInWater() && spec.isWaterPrey(target.getType()))) return false;
        LivingEntity nearFish = findNearbyLivingFish(spec);
        if (nearFish == null) return false;

        if (bear.getRandom().nextInt(100) >= BearConfig.FISH_COMMIT_PERCENT.get()) {
            rejectedShorePos = bear.blockPosition();
            return false;
        }
        fish = nearFish;
        fishItemTarget = null;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (bear.isVehicle() || tame.buildingbridges$isOrderedToSit()) return false;
        return switch (phase) {
            case APPROACH      -> hasFishTarget() && phaseTicks < APPROACH_TIMEOUT
                                  && !NaturalistBearDevourHoneyGoal.hasHoneyNearby(bear);
            case DIVE          -> hasFishTarget() && phaseTicks < LIVE_FISH_TIMEOUT;
            case CATCH         -> true;
            case RETRIEVE_ITEM -> true; // internal timeout handled inside tickRetrieveItem()
            case SURFACE       -> phaseTicks < SURFACE_TIMEOUT;
            case RETURN        -> drownHits <= MAX_DROWN_HITS;
            case EAT           -> !caughtStack.isEmpty();
        };
    }

    @Override
    public boolean isInterruptable() {
        return phase == Phase.APPROACH || phase == Phase.DIVE;
    }

    @Override
    public void start() {
        phaseTicks          = 0;
        chewTicks           = 0;
        drownHits           = 0;
        landTicks           = 0;
        returnTotalTicks    = 0;
        huntAttempted       = false;
        lastHurtTs          = bear.getLastHurtByMobTimestamp();
        enteredWater        = bear.isInWater();
        surfaceTarget       = null;
        returnNavStuckTicks = 0;
        tame.buildingbridges$setFishHunting(true);

        // Record the starting shore point.  If already in water (P0/P1 paths), scan immediately.
        // If on land, capture entry point once the bear first steps into water (tickApproach).
        shorePos = bear.isInWater() ? findNearbyLand() : null;

        // Priority 0: food in MAINHAND while already in water.
        if (fish == null && fishItemTarget == null && isFoodItem(bear.getMainHandItem())) {
            caughtStack = bear.getMainHandItem().copy();
            tame.buildingbridges$setDiving(false);
            tame.buildingbridges$setApproachingFish(false);
            lastHealth  = bear.getHealth();
            phase       = Phase.RETURN;
            return;
        }

        caughtStack = ItemStack.EMPTY;

        // Priority 1: dropped item in water — skip approach, go straight to retrieval.
        if (fishItemTarget != null && fishItemTarget.isAlive()) {
            tame.buildingbridges$setApproachingFish(true);
            tame.buildingbridges$setDiving(false);
            phase = Phase.RETRIEVE_ITEM;
            return;
        }

        // Priority 2: live fish — surface approach first.
        huntAttempted = true;
        tame.buildingbridges$setApproachingFish(true);
        tame.buildingbridges$setDiving(false);
        phase = Phase.APPROACH;
        if (fish != null)
            bear.getNavigation().moveTo(fish.getX(), bear.getY(), fish.getZ(), 1.0D);
    }

    @Override
    public void stop() {
        if (!caughtStack.isEmpty()) {
            if (drownHits > MAX_DROWN_HITS)
                tame.buildingbridges$spitOut(caughtStack);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        // If the live-fish hunt failed (no catch), apply a shorter cooldown so the bear
        // doesn't immediately retry the same school of fish it couldn't catch.
        if (caughtStack.isEmpty() && huntAttempted)
            tame.buildingbridges$markFailedHunt();
        if (natBear.isEating())  natBear.eat(false);
        if (natBear.isSitting()) natBear.setSitting(false);
        if (bear.isSprinting())  bear.setSprinting(false);
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        bear.getNavigation().stop();
        tame.buildingbridges$setSwimmingMode(false);
        tame.buildingbridges$setFishHunting(false);
        fish          = null;
        huntAttempted = false;
        if (fishItemTarget != null && fishItemTarget.isAlive()) fishItemTarget.setNoGravity(false);
        fishItemTarget      = null;
        caughtStack         = ItemStack.EMPTY;
        shorePos            = null;
        surfaceTarget       = null;
        returnNavStuckTicks = 0;
        returnTotalTicks    = 0;
    }

    // ── Per-tick dispatch ────────────────────────────────────────────────────────────────────

    @Override
    public void tick() {
        phaseTicks++;
        switch (phase) {
            case APPROACH      -> tickApproach();
            case DIVE          -> tickDive();
            case CATCH         -> tickCatch();
            case RETRIEVE_ITEM -> tickRetrieveItem();
            case SURFACE       -> tickSurface();
            case RETURN        -> tickReturn();
            case EAT           -> tickEat();
        }
    }

    // ── APPROACH: float at surface, move to above fish ───────────────────────────────────────

    private void tickApproach() {
        if (fish == null || !fish.isAlive()) {
            recoverAfterFishLost();
            return;
        }

        tame.buildingbridges$setApproachingFish(true);
        tame.buildingbridges$setDiving(false);
        bear.getLookControl().setLookAt(fish);

        // Record where we entered the water (the shore we came from).
        if (bear.isInWater() && !enteredWater) {
            enteredWater = true;
            shorePos = findNearbyLand();
        }

        // Navigate horizontally to above the fish.  Use bear's current Y so the ground nav
        // (canFloat=true) keeps path nodes at water+1 and the bear rides the surface.
        if (bear.getNavigation().isDone() || phaseTicks % APPROACH_REPATH == 0)
            bear.getNavigation().moveTo(fish.getX(), bear.getY(), fish.getZ(), 1.0D);

        // Once in water and within 2 blocks horizontally of the fish, decide to dive or catch.
        if (!bear.isInWater()) return;
        double dx = fish.getX() - bear.getX();
        double dz = fish.getZ() - bear.getZ();
        if (dx * dx + dz * dz > APPROACH_OVER_RADIUS_SQ) return;

        // Determine whether the fish is shallow (within 2 blocks of the surface) or deep.
        double surfaceY = findWaterSurfaceY(fish.getX(), fish.getY(), fish.getZ());
        if (fish.getY() >= surfaceY - SHALLOW_FISH_DEPTH) {
            // Fish is near the surface — skip the full dive, attack immediately.
            tame.buildingbridges$setApproachingFish(false);
            tame.buildingbridges$setDiving(bear.isInWater());
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            phase = Phase.CATCH;
            phaseTicks = 0;
        } else {
            // Fish is deep — begin the dive.
            tame.buildingbridges$setApproachingFish(false);
            tame.buildingbridges$setDiving(true);
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            phase = Phase.DIVE;
            phaseTicks = 0;
        }
    }

    // ── DIVE: direct velocity toward fish, submerging through the surface ────────────────────

    private void tickDive() {
        // Abort checks (only when in water).
        if (bear.isInWater()) {
            if (isDrowning()) { drownAbort(); return; }
            int hurtTs = bear.getLastHurtByMobTimestamp();
            if (hurtTs != lastHurtTs) {
                lastHurtTs = hurtTs;
                if (hurtTs > bear.tickCount - 10) {
                    LivingEntity attacker = bear.getLastHurtByMob();
                    if (attacker != null && attacker.isAlive() && attacker != fish) {
                        bear.setTarget(attacker);
                        drownAbort();
                        return;
                    }
                }
            }
            if (bear.isUnderWater() && bear.getAirSupply() <= 0) { drownAbort(); return; }
        }

        // Dead-fish recovery.
        if (fish != null && !fish.isAlive()) {
            recoverAfterFishLost();
            return;
        }
        if (fish == null) return;

        // Timeout — try to recover something before giving up.
        if (phaseTicks >= LIVE_FISH_TIMEOUT) {
            fish = null;
            recoverAfterFishLost();
            return;
        }

        tame.buildingbridges$setDiving(true);
        tame.buildingbridges$setApproachingFish(false);
        if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
        bear.getLookControl().setLookAt(fish);
        if (bear.isUnderWater()) breakIceAbove();

        // Blended impulse in 3D toward fish — smooth arc, works at any depth.
        Vec3 toFish = fish.position().subtract(bear.position());
        if (toFish.lengthSqr() > 0.25D) {
            Vec3 dir = toFish.normalize();
            Vec3 cur = bear.getDeltaMovement();
            bear.setDeltaMovement(
                cur.x * 0.8D + dir.x * DIVE_IMPULSE,
                cur.y * 0.8D + dir.y * DIVE_IMPULSE,
                cur.z * 0.8D + dir.z * DIVE_IMPULSE
            );
        }

        if (bear.distanceToSqr(fish) <= CATCH_DIST_SQ) {
            tame.buildingbridges$setApproachingFish(false);
            tame.buildingbridges$setDiving(bear.isInWater());
            phase = Phase.CATCH;
            phaseTicks = 0;
        }
    }

    // ── CATCH: grab animation, synthesize food item, go to SURFACE ───────────────────────────

    private void tickCatch() {
        if (fish == null || !fish.isAlive()) {
            // Fish died right before grab — scan for the dropped item (relaxed: item may be at surface).
            tame.buildingbridges$setDiving(false);
            fishItemTarget = findNearbyFoodItem(false);
            phase = Phase.RETRIEVE_ITEM;
            phaseTicks = 0;
            return;
        }
        tame.buildingbridges$setDiving(bear.isInWater());
        tame.buildingbridges$setApproachingFish(false);
        if (phaseTicks == 1) tame.buildingbridges$setGrabbing(true);
        bear.getLookControl().setLookAt(fish);
        if (bear.isInWater()) {
            // Brake so the bear doesn't overshoot.
            Vec3 cur = bear.getDeltaMovement();
            bear.setDeltaMovement(cur.x * 0.5D, cur.y * 0.5D, cur.z * 0.5D);
            Vec3 toFish = fish.position().subtract(bear.position());
            if (toFish.lengthSqr() > 0.25D) {
                Vec3 nudge = toFish.normalize().scale(0.06D);
                bear.setDeltaMovement(bear.getDeltaMovement().add(nudge));
            }
        }
        if (phaseTicks < GRAB_TICKS) return;

        // Kill fish and synthesize food in MAINHAND.
        caughtStack = fishToFood(fish.getType());
        bear.setItemSlot(EquipmentSlot.MAINHAND, caughtStack.copy());
        if (bear.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.SPLASH, fish.getX(), fish.getY(), fish.getZ(),
                14, 0.25D, 0.2D, 0.25D, 0.0D);
            sl.sendParticles(ParticleTypes.BUBBLE, fish.getX(), fish.getY(), fish.getZ(),
                8, 0.2D, 0.2D, 0.2D, 0.02D);
        }
        bear.playSound(SoundEvents.GENERIC_SPLASH, 0.5F, 1.5F);
        fish.discard();
        fish = null;
        tame.buildingbridges$markHunted();
        if (shorePos == null) shorePos = findNearbyLand();
        lastHealth = bear.getHealth();
        drownHits  = 0;
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        phase      = Phase.SURFACE;
        phaseTicks = 0;
    }

    // ── RETRIEVE_ITEM: pick up a dropped fish item (fallback when fish dies first) ──────────

    private void tickRetrieveItem() {
        // Safety timeout.
        if (phaseTicks >= LIVE_FISH_TIMEOUT) {
            transitionToSurface(false);
            return;
        }

        // Scan for the item if we don't have a reference yet.
        if (fishItemTarget == null) {
            fishItemTarget = findNearbyFoodItem(false); // relaxed: item may be at surface
            if (fishItemTarget == null) {
                // Nothing found — surface empty-handed (no alt-fish chain).
                transitionToSurface(false);
                return;
            }
        }

        if (!fishItemTarget.isAlive()) {
            fishItemTarget = null;
            return; // re-scan next tick
        }

        fishItemTarget.setNoGravity(true);
        fishItemTarget.hasImpulse = true;
        bear.getLookControl().setLookAt(fishItemTarget);

        double itemDepth = bear.getY() - fishItemTarget.getY();
        if (itemDepth > 1.5D) {
            // Item has sunk — dive directly to it.
            tame.buildingbridges$setDiving(true);
            tame.buildingbridges$setApproachingFish(false);
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            Vec3 toItem = fishItemTarget.position().subtract(bear.position());
            if (toItem.lengthSqr() > 0.25D) {
                Vec3 dir = toItem.normalize();
                Vec3 cur = bear.getDeltaMovement();
                bear.setDeltaMovement(
                    cur.x * 0.8D + dir.x * DIVE_IMPULSE,
                    cur.y * 0.8D + dir.y * DIVE_IMPULSE,
                    cur.z * 0.8D + dir.z * DIVE_IMPULSE
                );
            }
        } else {
            // Item is near the surface — float and navigate to it; gently pull it toward the bear.
            tame.buildingbridges$setDiving(false);
            tame.buildingbridges$setApproachingFish(true);
            Vec3 pull = bear.position().subtract(fishItemTarget.position()).normalize().scale(0.35D);
            fishItemTarget.setDeltaMovement(pull);
            if (bear.getNavigation().isDone() || phaseTicks % REPATH_INTERVAL == 0)
                bear.getNavigation().moveTo(fishItemTarget.getX(), bear.getY(),
                        fishItemTarget.getZ(), 1.0D);
        }

        if (fishItemTarget.isAlive() && bear.distanceToSqr(fishItemTarget) <= PICKUP_DIST_SQ)
            pickUpFishItem(fishItemTarget);
    }

    // ── SURFACE: ascend from depth with catch ────────────────────────────────────────────────

    private void tickSurface() {
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);

        // Not submerged any more — switch to RETURN.
        if (!bear.isInWater() || !bear.isUnderWater()) {
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            if (shorePos == null) shorePos = findNearbyLand();
            lastHealth    = bear.getHealth();
            drownHits     = 0;
            surfaceTarget = null;
            phase         = Phase.RETURN;
            phaseTicks    = 0;
            return;
        }

        // Every SURFACE_RETRY_INTERVAL ticks, re-evaluate overhead blockage and pick an
        // alternate exit column if the direct path up is obstructed (e.g. overhanging leaves).
        if (phaseTicks % SURFACE_RETRY_INTERVAL == 0) {
            surfaceTarget = isOverheadBlocked() ? findClearSurfaceColumn() : null;
        }

        if (surfaceTarget != null) {
            // Blocked overhead — redirect horizontally toward the clear column while still
            // rising gently.  Once we clear the obstruction we'll continue straight up.
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            Vec3 toTarget = new Vec3(
                    surfaceTarget.getX() + 0.5 - bear.getX(), 0,
                    surfaceTarget.getZ() + 0.5 - bear.getZ()).normalize();
            Vec3 cur = bear.getDeltaMovement();
            bear.setDeltaMovement(
                    cur.x * 0.7D + toTarget.x * DIVE_IMPULSE,
                    cur.y * 0.8D + SURFACE_IMPULSE * 0.5D,
                    cur.z * 0.7D + toTarget.z * DIVE_IMPULSE);
            return;
        }

        // Normal clear path — push straight up. Actively damp horizontal (×0.5) to kill
        // residual dive momentum so the bear ascends nearly vertically.
        // RETURN's ground nav handles all horizontal navigation once the bear surfaces.
        breakIceAbove();
        if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
        Vec3 cur = bear.getDeltaMovement();
        bear.setDeltaMovement(cur.x * 0.5D, cur.y * 0.8D + SURFACE_IMPULSE, cur.z * 0.5D);
    }

    // ── RETURN: paddle to recorded entry shore point ─────────────────────────────────────────

    private void tickReturn() {
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        // Drop any lingering combat target — bear is carrying its catch and must reach shore.
        bear.setTarget(null);

        // Hard lock: keep catch in MAINHAND every tick.
        if (!caughtStack.isEmpty() && !bear.getMainHandItem().is(caughtStack.getItem()))
            bear.setItemSlot(EquipmentSlot.MAINHAND, caughtStack.copy());

        float hp = bear.getHealth();
        if (hp < lastHealth && isDrowning()) drownHits++;
        lastHealth = hp;

        if (!bear.isInWater()) {
            tame.buildingbridges$setSwimmingMode(false);
            if (bear.onGround()) {
                if (++landTicks >= LAND_CONFIRM_TICKS) toEat();
            } else {
                landTicks = 0;
            }
            return;
        }
        landTicks = 0;

        // Cumulative in-water timeout — covers the RETURN↔EAT bounce loop where phaseTicks
        // resets to 0 each cycle (tickEat sends back to RETURN with phaseTicks=0 when in water).
        // When we've been stuck in water for over a minute, spit the catch and exit cleanly.
        if (++returnTotalTicks >= RETURN_TOTAL_TIMEOUT) {
            if (!caughtStack.isEmpty()) tame.buildingbridges$spitOut(caughtStack);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            caughtStack = ItemStack.EMPTY;
            toEat(); // canContinueToUse(EAT) checks !caughtStack.isEmpty() → false → goal stops next tick
            return;
        }
        if (phaseTicks >= RETURN_TIMEOUT) {
            if (!bear.isInWater()) { toEat(); return; }
            // Still in water after a full timeout window — the recorded shore point is
            // likely unreachable (or was never truly dry), so forcing toEat() here would
            // just have tickEat()'s own isInWater() check bounce us straight back to
            // RETURN with phaseTicks reset, producing a RETURN<->EAT flicker. Discard the
            // point and try a different one instead.
            shorePos = findNearbyLand(shorePos);
            returnNavStuckTicks = 0;
            phaseTicks = 0;
        }

        // Shore target: prefer the recorded entry point; only re-scan when null.
        if (shorePos == null) shorePos = findNearbyLand();

        if (bear.isUnderWater()) {
            // Shouldn't normally reach here (SURFACE phase handles ascent), but handle as safety.
            // Same as tickSurface: straight up with horizontal damping.
            breakIceAbove();
            tame.buildingbridges$setSwimmingMode(false);
            if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
            Vec3 cur = bear.getDeltaMovement();
            bear.setDeltaMovement(cur.x * 0.5D, cur.y * 0.8D + SURFACE_IMPULSE, cur.z * 0.5D);
        } else {
            // At the surface — ground nav paddles back to the entry shore.
            tame.buildingbridges$setSwimmingMode(false);
            if (bear.getNavigation().isDone() || phaseTicks % REPATH_INTERVAL == 0) {
                if (shorePos != null) {
                    bear.getNavigation().moveTo(shorePos.getX() + 0.5D, shorePos.getY(),
                            shorePos.getZ() + 0.5D, 0.85D);
                    // If the pathfinder immediately gives up (e.g. shore blocked by overhanging
                    // leaves blocking the jump clearance), count it.  After enough failures,
                    // discard the current shorePos and scan for a better one.
                    if (bear.getNavigation().isDone()) {
                        if (++returnNavStuckTicks >= RETURN_NAV_STUCK_LIMIT) {
                            shorePos = findNearbyLand(shorePos);
                            returnNavStuckTicks = 0;
                        }
                    } else {
                        returnNavStuckTicks = 0;
                    }
                } else {
                    bear.getNavigation().moveTo(bear.getX() + bear.getLookAngle().x * 4,
                            bear.getY(), bear.getZ() + bear.getLookAngle().z * 4, 0.85D);
                }
            }
        }
    }

    // ── EAT ─────────────────────────────────────────────────────────────────────────────────

    private void tickEat() {
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        tame.buildingbridges$setSwimmingMode(false);
        if (bear.isInWater()) {
            if (natBear.isEating()) natBear.eat(false);
            if (natBear.isSitting()) natBear.setSitting(false);
            lastHealth = bear.getHealth();
            landTicks  = 0;
            phase      = Phase.RETURN;
            phaseTicks = 0;
            return;
        }
        bear.getNavigation().stop();
        if (!natBear.isSitting()) natBear.setSitting(true);
        natBear.eat(true);
        if (++chewTicks >= CHEW_TICKS) {
            boolean wasHoney = NaturalistBearDevourHoneyGoal.isHoneyItem(caughtStack);
            natBear.eat(false);
            natBear.setSitting(false);
            bear.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            bear.heal(BearConfig.FOOD_HEAL_ADULT.get());
            bear.playSound(SoundEvents.PLAYER_BURP, 0.6F, 1.2F);
            if (wasHoney) {
                tame.buildingbridges$triggerHoneyed();
                if (bear.getRandom().nextInt(100) < BearConfig.HONEY_SOFTEN_PERCENT.get())
                    tame.buildingbridges$modifyTemper(-1);
                tame.buildingbridges$honeyTribute();
            }
            caughtStack = ItemStack.EMPTY;
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────────────────

    private void toEat() {
        phase      = Phase.EAT;
        phaseTicks = 0;
        chewTicks  = 0;
    }

    /** Transition to SURFACE, optionally clearing the caught stack. */
    private void transitionToSurface(boolean hasCatch) {
        if (!hasCatch) caughtStack = ItemStack.EMPTY;
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        if (!bear.getNavigation().isDone()) bear.getNavigation().stop();
        if (shorePos == null) shorePos = findNearbyLand();
        lastHealth = bear.getHealth();
        drownHits  = 0;
        phase      = Phase.SURFACE;
        phaseTicks = 0;
    }

    /** Called when fish is dead/gone.  Tries dropped item → surface empty (no alt-fish chain). */
    private void recoverAfterFishLost() {
        fish = null;
        ItemEntity dropped = findNearbyFoodItem(false); // relaxed: item may still be at surface
        if (dropped != null) {
            fishItemTarget = dropped;
            tame.buildingbridges$setDiving(false);
            tame.buildingbridges$setApproachingFish(true);
            phase = Phase.RETRIEVE_ITEM;
            phaseTicks = 0;
            return;
        }
        rejectedShorePos = bear.blockPosition();
        transitionToSurface(false);
    }

    private void pickUpFishItem(ItemEntity item) {
        caughtStack = item.getItem().copy();
        if (caughtStack.getCount() > 1) caughtStack.setCount(1);
        item.discard();
        fishItemTarget = null;
        bear.setItemSlot(EquipmentSlot.MAINHAND, caughtStack.copy());
        if (bear.level() instanceof ServerLevel sl)
            sl.sendParticles(ParticleTypes.BUBBLE, item.getX(), item.getY(), item.getZ(),
                4, 0.2D, 0.1D, 0.2D, 0.02D);
        tame.buildingbridges$markHunted();
        if (shorePos == null) shorePos = findNearbyLand();
        lastHealth = bear.getHealth();
        drownHits  = 0;
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        phase = Phase.SURFACE;
        phaseTicks = 0;
    }

    private void drownAbort() {
        tame.buildingbridges$setDiving(false);
        tame.buildingbridges$setApproachingFish(false);
        fish           = null;
        fishItemTarget = null;
        scanCooldown   = AIR_RECOVERY_TICKS;
    }

    private boolean hasFishTarget() {
        if (fishItemTarget != null && fishItemTarget.isAlive()) return true;
        return fish != null && !EcosystemTameGuard.isProtectedPet(fish); // include recently-dead for one-tick dead-fish recovery
    }

    private boolean isDrowning() {
        DamageSource src = bear.getLastDamageSource();
        return src != null && src.is(DamageTypes.DROWN);
    }

    /** Ascends from startY at (x,z) to find the Y of the first non-fluid block (= water surface). */
    private double findWaterSurfaceY(double x, double startY, double z) {
        Level level = bear.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos((int)x, (int)startY, (int)z);
        while (pos.getY() < (int)startY + 48 && !level.getFluidState(pos).isEmpty())
            pos.move(Direction.UP);
        return pos.getY();
    }

    private ItemEntity findNearbyFoodItem() {
        return findNearbyFoodItem(true);
    }

    /**
     * @param requireInWater true for opportunistic canUse() scans (prevents chasing land drops);
     *                       false for recovery after a fish kill where the item may still be
     *                       at the water surface and not yet fully submerged.
     */
    private ItemEntity findNearbyFoodItem(boolean requireInWater) {
        double r = BearConfig.FISH_HUNT_SCAN_RADIUS.get();
        List<ItemEntity> items = bear.level().getEntitiesOfClass(ItemEntity.class,
            bear.getBoundingBox().inflate(r, 4.0D, r),
            e -> e.isAlive() && (!requireInWater || e.isInWater()) && isFoodItem(e.getItem()));
        if (items.isEmpty()) return null;
        ItemEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (ItemEntity e : items) {
            double d = bear.distanceToSqr(e);
            if (d < bestSq) { bestSq = d; best = e; }
        }
        return best;
    }

    private LivingEntity findNearbyLivingFish(EcosystemSpec spec) {
        double r = BearConfig.FISH_HUNT_SCAN_RADIUS.get();
        List<LivingEntity> candidates = bear.level().getEntitiesOfClass(LivingEntity.class,
            bear.getBoundingBox().inflate(r, 4.0D, r),
            e -> e.isAlive() && e.isInWater() && !EcosystemTameGuard.isProtectedPet(e) && spec.isWaterPrey(e.getType()));
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = bear.distanceToSqr(e);
            if (d < bestSq) { bestSq = d; best = e; }
        }
        return best;
    }

    private static boolean isFoodItem(ItemStack stack) {
        return NaturalistBearDevourHoneyGoal.isHoneyItem(stack)
            || NaturalistBearDevourHoneyGoal.isBearFood(stack)
            || NaturalistBearDevourHoneyGoal.isBearBerry(stack);
    }

    private void breakIceAbove() {
        if (bear.tickCount % 5 != 0) return;
        if (!(bear.level() instanceof ServerLevel sl)) return;
        BlockPos base = bear.blockPosition();
        for (int dy = 1; dy <= 5; dy++) {
            BlockPos check = base.above(dy);
            var bs = bear.level().getBlockState(check);
            if (bs.is(net.minecraft.world.level.block.Blocks.ICE)
                    || bs.is(net.minecraft.world.level.block.Blocks.PACKED_ICE)
                    || bs.is(net.minecraft.world.level.block.Blocks.BLUE_ICE)
                    || bs.is(net.minecraft.world.level.block.Blocks.FROSTED_ICE)) {
                sl.destroyBlock(check, true, bear);
                break;
            }
            if (!bs.getFluidState().isEmpty()) continue;
            if (!bs.isAir()) break;
            break;
        }
    }

    /** True when a solid non-fluid block lies between the bear's eye level and the water surface. */
    private boolean isOverheadBlocked() {
        Level level = bear.level();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(
                (int) bear.getX(), (int) bear.getEyeY(), (int) bear.getZ());
        for (int i = 0; i < 20; i++) {
            pos.move(Direction.UP);
            if (!level.getFluidState(pos).isEmpty()) continue; // still water — keep scanning
            return !level.getBlockState(pos).isAir();           // non-air non-fluid = blocked
        }
        return false;
    }

    /** Finds the closest column within SURFACE_SCAN_R that has a clear (unobstructed) path
     *  from the bear's current depth straight up to open air. */
    private BlockPos findClearSurfaceColumn() {
        Level level = bear.level();
        int ox = (int) bear.getX();
        int oy = (int) bear.getEyeY();
        int oz = (int) bear.getZ();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -SURFACE_SCAN_R; dx <= SURFACE_SCAN_R; dx++) {
            for (int dz = -SURFACE_SCAN_R; dz <= SURFACE_SCAN_R; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(ox + dx, oy, oz + dz);
                boolean blocked = false;
                for (int i = 0; i < 20; i++) {
                    pos.move(Direction.UP);
                    if (!level.getFluidState(pos).isEmpty()) continue;
                    if (!level.getBlockState(pos).isAir()) blocked = true;
                    break;
                }
                if (!blocked) {
                    double dist = dx * dx + dz * dz;
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = new BlockPos(ox + dx, oy, oz + dz);
                    }
                }
            }
        }
        return best;
    }

    private static final int[] MARGIN_DX = {-1, -1, -1, 0, 0, 1, 1, 1};
    private static final int[] MARGIN_DZ = {-1, 0, 1, -1, 1, -1, 0, 1};

    /**
     * True when every neighboring block around {@code m} (same Y) is also fluid-free.  A bear's
     * bounding box is wider than one block, so a landing spot sitting right at the waterline can
     * still overlap an adjacent water block and read {@code isInWater() == true} even after
     * "arriving" — this margin check guarantees genuinely dry footing, not just a dry center tile.
     */
    private boolean hasDryMargin(Level level, BlockPos m) {
        for (int i = 0; i < MARGIN_DX.length; i++)
            if (!level.getFluidState(m.offset(MARGIN_DX[i], 0, MARGIN_DZ[i])).isEmpty()) return false;
        return true;
    }

    private BlockPos findNearbyLand() {
        return findNearbyLand(null);
    }

    /** @param avoid a previously-picked point to exclude (e.g. one that proved unreachable),
     *               so re-scans don't just pick the same spot again. */
    private BlockPos findNearbyLand(BlockPos avoid) {
        Level level = bear.level();
        BlockPos origin = bear.blockPosition();
        BlockPos.MutableBlockPos surf = new BlockPos.MutableBlockPos(origin.getX(), origin.getY(), origin.getZ());
        while (surf.getY() < origin.getY() + 48 && !level.getFluidState(surf).isEmpty())
            surf.move(Direction.UP);
        int surfaceY = surf.getY();

        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestHorizSq = Double.MAX_VALUE;
        for (int dx = -LAND_SCAN_R; dx <= LAND_SCAN_R; dx++) {
            for (int dz = -LAND_SCAN_R; dz <= LAND_SCAN_R; dz++) {
                for (int dy = -2; dy <= 4; dy++) {
                    m.set(origin.getX() + dx, surfaceY + dy, origin.getZ() + dz);
                    if (avoid != null && m.equals(avoid)) continue;
                    if (!level.getFluidState(m).isEmpty()) continue;
                    if (!level.getBlockState(m).getCollisionShape(level, m).isEmpty()) continue;
                    if (!level.getFluidState(m.below()).isEmpty()) continue;
                    if (level.getBlockState(m.below()).getCollisionShape(level, m.below()).isEmpty()) continue;
                    // Require at least one clear block above the landing spot so the bear can
                    // actually step up — overhanging leaves/slabs block the jump in pathfinding.
                    BlockPos above1 = m.above();
                    if (!level.getBlockState(above1).getCollisionShape(level, above1).isEmpty()) continue;
                    if (!hasDryMargin(level, m)) continue;
                    double horizSq = (double)(dx * dx + dz * dz);
                    if (horizSq < bestHorizSq) { bestHorizSq = horizSq; best = m.immutable(); }
                }
            }
        }
        return best;
    }

    private static ItemStack fishToFood(EntityType<?> type) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(type);
        String path = id == null ? "" : id.getPath().toLowerCase(Locale.ROOT);
        if (path.contains("salmon"))      return new ItemStack(Items.SALMON);
        if (path.contains("tropical"))    return new ItemStack(Items.TROPICAL_FISH);
        if (path.contains("puffer"))      return new ItemStack(Items.PUFFERFISH);
        if (path.contains("bass"))        return modItem("naturalist", "bass");
        if (path.contains("catfish"))     return modItem("alexsmobs", "raw_catfish");
        if (path.contains("flying_fish")) return modItem("alexsmobs", "flying_fish");
        if (path.contains("aerglow"))     return modItem("deep_aether", "raw_aerglow_fish");
        return new ItemStack(Items.COD);
    }

    private static ItemStack modItem(String namespace, String itemPath) {
        var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(namespace, itemPath));
        return item != null ? new ItemStack(item) : new ItemStack(Items.COD);
    }
}
