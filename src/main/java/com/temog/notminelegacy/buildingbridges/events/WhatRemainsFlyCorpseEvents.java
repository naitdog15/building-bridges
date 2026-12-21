package com.temog.notminelegacy.buildingbridges.events;

import com.github.alexthe666.alexsmobs.entity.AMEntityRegistry;
import com.github.alexthe666.alexsmobs.entity.EntityFly;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMFlyCorpseAttractionGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.AMFlyCorpseFleeGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.CorpseFlyAccessibility;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMFlyLandable;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import com.temog.notminelegacy.whatremains.WhatRemainsConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;
import com.temog.notminelegacy.whatremains.entity.DecayStage;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The "if What Remains and Alex's Mobs is present, flies are attracted to dead bodies and have a
 * high chance to spawn around them, specifically decomposing ones" half of FX-27 — see
 * {@code reference/session_context/2026-07-12/fx27-frog-fly-hunt.md} for the frog-eats-fly half
 * this completes.
 *
 * <p>{@code whatremains} is always present (bundled in this same jar under its own modId, not an
 * optional external mod — see {@code CLAUDE.md}'s modId table), so {@link CorpseEntity} is
 * imported directly with no runtime gate. Registered only from {@code BuildingBridges}'s
 * {@code alexsmobs}-loaded block — without AM there's no fly entity to attract or spawn.
 *
 * <p>Two responsibilities:
 * <ul>
 *   <li>On join, wires {@link AMFlyCorpseAttractionGoal} (approach/hover/land) and
 *   {@link AMFlyCorpseFleeGoal} (retreat when a player closes in, return once it holds still) onto
 *   every fly (dedup-guarded, same convention as {@link AlexsMobsFrogPredationEvents}) and tracks
 *   every corpse in a {@link WeakHashMap}-backed set — cheap membership, and entries fall out on
 *   their own once a corpse is GC'd (nothing else holds a reference once the level discards it).</li>
 *   <li>Every {@code spawnCheckIntervalTicks} ({@link FlyConfig#SPAWN_CHECK_INTERVAL_TICKS}) ticks
 *   (per corpse — see {@link #onServerTick}'s per-entity-id spread, not a single shared clock
 *   every corpse fires on at once), rolls a decay-stage/environment-weighted "attract-a-crowd"
 *   chance to spawn a fly nearby — see {@link #trySpawnFlies} — capped by a per-corpse fly count
 *   ({@link FlyConfig#MAX_FLIES_PER_CORPSE}) so a single body can't spawn an unbounded swarm.</li>
 * </ul>
 *
 * <p><b>Round 17 — "attract-a-crowd."</b> Spawning used to be a flat independent roll every check
 * regardless of how many flies already existed near the corpse (short of the cap). Real carrion
 * flies don't materialize as a swarm all at once — one arrives, and only once it's actually settled
 * in for a while do others show up. Now: with zero flies currently LANDED on the corpse (not just
 * nearby — {@link CorpseEntity#getLandedFlyCount()}), only a slow {@link #seedSpawnChance} roll can
 * spawn a single seed fly. Once that fly stays landed long enough to satisfy
 * {@link CorpseEntity#hasAttractedFlyCrowd()} (the corpse's own "max suck value" latch — see its
 * javadoc), a faster {@link #crowdJoinSpawnChance} takes over for filling in the rest, up to
 * {@link FlyConfig#MAX_FLIES_PER_CORPSE}. Both base rates are also lower than before, and now
 * scaled per environmental style — see {@link #environmentSpawnMultiplier}.
 *
 * <p><b>Round 18 (LB-06)</b> — every constant this class used to hardcode became a
 * {@link FlyConfig} read at its own use site instead (see {@link FlyConfig}'s javadoc for the
 * no-cache convention that read follows), so the whole spawn surface is now user-configurable:
 * per-stage chances, the per-corpse cap, the check interval, the crowd multiplier, the placement
 * radii, and the environment multipliers. Per the user's decision, every per-stage rate was
 * roughly halved from its round-17 value and the per-corpse cap dropped from {@code 6} to
 * {@code 4}; {@code crowdJoinMultiplier} dropped from {@code 2.5} to the user's explicit
 * {@code 1.75}. {@code spawnChanceMidDecay} and {@code spawnChanceLateDecay} also split from one
 * shared hardcoded {@code 0.18} into two independent keys, so the stage curve can be reshaped
 * without further code changes — see {@link #baseSpawnChance}.
 */
public final class WhatRemainsFlyCorpseEvents {

    private static final Logger LOGGER = LogUtils.getLogger();

    private WhatRemainsFlyCorpseEvents() {}

    // Round 18 (LB-06): the per-stage chances, per-corpse cap, check interval, crowd multiplier,
    // spawn-placement radii, and desert/cave environment multipliers that used to live here as
    // hardcoded constants are now FlyConfig reads at their own use site instead — see
    // baseSpawnChance, trySpawnFlies, spawnFlyNear, findSafeNearbyPosition, crowdJoinSpawnChance,
    // and environmentSpawnMultiplier for where each one now lives, and FlyConfig's own javadoc for
    // the no-cache convention (FIELD.get() at each use site, never baked into a static field here).
    // MAX_PLACEMENT_ATTEMPTS and ENVIRONMENT_MULTIPLIER_THRESHOLD below are NOT config knobs —
    // they're out of LB-06's spawn-surface scope (see FlyConfig's R2-9 scope note) — and stay
    // hardcoded on purpose.

    /** Bounded retries for finding a passable spot before falling back to a tight, low-risk radius
     *  right next to the corpse — see {@link #spawnFlyNear}. */
    private static final int MAX_PLACEMENT_ATTEMPTS = 6;

    /** How present a scorch/calcify tracker must be before its spawn-chance multiplier applies —
     *  matches {@code CorpseFlyAccessibility}'s own "meaningfully present, not just a graze" bar. */
    private static final float ENVIRONMENT_MULTIPLIER_THRESHOLD = 0.3F;

    private static final Set<CorpseEntity> TRACKED_CORPSES =
            Collections.newSetFromMap(new WeakHashMap<>());

    private static int tickCounter;

    /** Process-wide one-shot guard for {@link #warnFlyLandableMixinMissing()} — see its javadoc. */
    private static final AtomicBoolean WARNED_FLY_LANDABLE_MIXIN_MISSING = new AtomicBoolean();

    public static void register() {
        MinecraftForge.EVENT_BUS.register(WhatRemainsFlyCorpseEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();

        if (entity instanceof EntityFly fly) {
            // Both goals below cast the fly to IAMFlyLandable in their constructors; guard here,
            // at the single site that constructs them, rather than inside each goal — if the
            // landed-state mixin didn't apply for whatever reason, sit this feature out instead of
            // crashing the join event.
            if (!(fly instanceof IAMFlyLandable)) {
                warnFlyLandableMixinMissing();
                return;
            }
            if (fly.goalSelector.getAvailableGoals().stream()
                    .noneMatch(g -> g.getGoal() instanceof AMFlyCorpseAttractionGoal)) {
                // Priorities 0/-1 — deliberately BELOW (more urgent than) every native MOVE-flag
                // goal EntityFly.registerGoals() registers (Breed=1, Tempt=2, FollowParent=3,
                // AvoidEntityGoal<Spider>=3, AnnoyZombieGoal=4, WanderGoal=5), not just "tied" with
                // whichever of those an earlier version shared a number with. That earlier
                // same-priority-tie scheme was a real bug, not a harmless coincidence: vanilla
                // GoalSelector's arbitration (see WrappedGoal#canBeReplacedBy — a running goal can
                // only be preempted by a STRICTLY lower priority number) never lets two goals at the
                // SAME number swap control of a shared flag, and since availableGoals is a
                // LinkedHashSet in insertion order, EntityFly's own native goals (added first, in
                // its own registerGoals()) always get first refusal of the MOVE flag over ours
                // (added later, from this join listener) every tick both could run. Concretely: the
                // old priority-4 tie with AnnoyZombieGoal meant the attraction goal could NEVER
                // start (canUse() wasn't even called — goalCanBeReplacedForAllFlags short-circuits
                // first) for as long as AnnoyZombieGoal was actively chasing a nearby
                // zombie/husk/drowned/zombie_villager (data/alexsmobs/tags/entity_types/
                // fly_hurt_targets.json) — a scenario very plausibly co-located with a corpse in
                // the first place. The old priority-3 tie with FollowParentGoal/AvoidEntityGoal
                // <Spider> had the identical latent flaw for the flee goal. Root-caused via
                // reference/forge-1.20.1-mapped-src/net/minecraft/world/entity/ai/goal/
                // {GoalSelector,WrappedGoal}.java, not guessed.
                //
                // Giving both goals priority numbers no native goal ever uses sidesteps the
                // arbitration bug entirely rather than relocating it to a different native pair:
                // both can now always preempt (and can never be blocked/preempted by) ANY native
                // fly behavior, including breeding/tempting/parent-following/spider-avoidance —
                // an intentional trade against the previous, narrower "still below FollowParent/
                // AvoidSpider" intent, made because reliably letting a corpse-attracted fly actually
                // engage the corpse matters more than those edge cases, and there is no integer
                // that both avoids every native tie AND stays strictly between FollowParent/
                // AvoidSpider(3) and WanderGoal(5) (the only such integer is 4, which is exactly the
                // AnnoyZombieGoal slot this fix moves away from). Same "always-win" precedent as
                // NaturalistBearFloatGoal(0)/HunterCombatDashGoal(-1) elsewhere in this codebase.
                AMFlyCorpseAttractionGoal attractionGoal = new AMFlyCorpseAttractionGoal(fly);
                fly.goalSelector.addGoal(0, attractionGoal);
                // Strictly above the attraction goal (0) so it preempts hovering/landing the
                // instant a player closes in; see AMFlyCorpseFleeGoal's own javadoc for the
                // retreat/return-when-stationary shape.
                fly.goalSelector.addGoal(-1, new AMFlyCorpseFleeGoal(fly, attractionGoal));
            }
            return;
        }

        if (entity instanceof CorpseEntity corpse) {
            TRACKED_CORPSES.add(corpse);
        }
    }

    /** Logs once, process-wide, the moment a fly turns up without {@link IAMFlyLandable} —
     *  e.g. the BuildingBridges mixin jar's {@code MixinConfigs} manifest attribute went missing,
     *  so none of this mod's mixins wove in at all. Never throws past this: worst case is a fly
     *  with no corpse-attraction goals, not a crashed join event. */
    private static void warnFlyLandableMixinMissing() {
        if (WARNED_FLY_LANDABLE_MIXIN_MISSING.compareAndSet(false, true)) {
            LOGGER.warn("[BuildingBridges] Alex's Mobs EntityFly is missing the BuildingBridges "
                    + "landed-state mixin (MixinConfigs manifest attribute missing from the jar?); "
                    + "fly corpse bridge disabled");
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (TRACKED_CORPSES.isEmpty()) return;
        tickCounter++;

        // Read once per SERVER TICK, not once per corpse inside the loop below — the config value
        // cannot change mid-tick, so re-reading it per corpse would just be redundant work on a
        // path that already scales with the number of tracked corpses. Defensively re-clamp to
        // >= 1 here even though FlyConfig's own defineInRange already floors spawnCheckIntervalTicks
        // at 1 — Math.floorMod by a zero divisor throws ArithmeticException, which would crash the
        // server tick loop for as long as any corpse remained tracked, and a single upstream floor
        // is not something this call site should have to trust never regresses (a future config
        // migration bug, or defineInRange itself being edited without noticing this dependency).
        int spawnCheckIntervalTicks = Math.max(1, FlyConfig.SPAWN_CHECK_INTERVAL_TICKS.get());

        for (CorpseEntity corpse : TRACKED_CORPSES) {
            if (corpse.isRemoved()) continue;
            // Spread each corpse's own once-per-spawnCheckIntervalTicks check across the interval
            // by its entity id, rather than a single shared counter gating every tracked corpse on
            // the exact same tick — same overall check frequency per corpse, just decorrelated
            // across corpses so a world with several bodies doesn't burst all of their (real,
            // AABB-scanning) checks into one tick every interval.
            if (Math.floorMod(tickCounter + corpse.getId(), spawnCheckIntervalTicks) != 0) continue;
            if (!(corpse.level() instanceof ServerLevel serverLevel)) continue;
            trySpawnFlies(serverLevel, corpse);
        }
    }

    private static void trySpawnFlies(ServerLevel level, CorpseEntity corpse) {
        // Config-UI whole-bridge master switch: off means no fly spawning at all.
        if (!FlyConfig.bridgeEnabled()) return;
        // LB-06 master gate, checked first since it's the cheapest possible reject — when false,
        // no new flies spawn near a corpse and the vulture-landing scatter (handled elsewhere)
        // never fires either; flies already present near a corpse for unrelated reasons (a native
        // AM spawn, a player-summoned one) are unaffected.
        if (!FlyConfig.ENABLE_FLY_CORPSE_SPAWNING.get()) return;

        // Same "is a fly even able to reach this, and is this corpse even appealing" gate the
        // attraction goal uses — a fully submerged (any liquid), sealed-in, or environmentally
        // repulsive (charred/frozen/nether-ash/ocean-bloated — round 17) corpse should never spring
        // fresh flies out of nowhere near it (round 14, see CorpseFlyAccessibility's javadoc).
        if (!CorpseFlyAccessibility.isAccessible(corpse)) return;

        // Round 17, spawn-only (attraction/landing don't use this — see CorpseFlyAccessibility's
        // javadoc): a corpse in lava was passing the check above yet still spawning flies directly
        // onto it, which then died the instant they touched the lava. Require a genuine flood-filled
        // path to open sky before conjuring a brand-new fly, not just "isAccessible() didn't reject
        // it" — a corpse with no real way out to the surface shouldn't spring flies at all.
        if (!CorpseFlyAccessibility.hasSkyPathAccess(corpse)) return;

        AABB nearby = corpse.getBoundingBox().inflate(FlyConfig.SPAWN_COUNT_RADIUS.get());
        int existingNearby = level.getEntitiesOfClass(EntityFly.class, nearby).size();
        if (existingNearby >= FlyConfig.MAX_FLIES_PER_CORPSE.get()) return;

        // "Attract-a-crowd" (round 17): with nobody landed yet, only the slow seed chance can start
        // things off — one scout, not an instant swarm. Once that scout has stuck around long enough
        // to call in reinforcements (corpse.hasAttractedFlyCrowd()), the faster join chance takes
        // over. Before the crowd is called AND at least one fly is already landed, deliberately do
        // NOT roll again — wait for the seed fly to either satisfy the threshold or leave (which
        // resets its own progress), rather than stacking independent rolls on top of it.
        boolean crowdCalled = corpse.hasAttractedFlyCrowd();
        if (corpse.getLandedFlyCount() > 0 && !crowdCalled) return;

        double chance = crowdCalled
                ? crowdJoinSpawnChance(corpse)
                : seedSpawnChance(corpse);
        if (chance <= 0.0D || level.random.nextDouble() >= chance) return;

        spawnFlyNear(level, corpse);
    }

    private static void spawnFlyNear(ServerLevel level, CorpseEntity corpse) {
        EntityFly fly = AMEntityRegistry.FLY.get().create(level);
        if (fly == null) return;

        // Round 17 — spawn position is an "area around the corpse" scaled to how far THIS corpse
        // can actually pull a fly in from, not a fixed tight radius. Never further than the
        // configured spawnRangeFraction of AMFlyCorpseAttractionGoal#attractionRange, so a
        // freshly-spawned fly always lands within its own catchment and immediately has somewhere
        // to go, and never further than the configured maxSpawnDistance ceiling even at the widest
        // attraction range, so it still reads as "near this specific body" rather than "somewhere
        // vaguely in the area." getEffectiveMaxSpawnDistance() is used for that ceiling rather than
        // MAX_SPAWN_DISTANCE.get() directly, per FlyConfig's own contract — it clamps a
        // misconfigured maxSpawnDistance < minSpawnDistance instead of inverting the annulus below.
        double range = AMFlyCorpseAttractionGoal.attractionRange(corpse.getDecayStage());
        double maxDist = Math.max(FlyConfig.MIN_SPAWN_DISTANCE.get(),
                Math.min(FlyConfig.getEffectiveMaxSpawnDistance(), range * FlyConfig.SPAWN_RANGE_FRACTION.get()));

        BlockPos placement = findSafeNearbyPosition(level, corpse, maxDist);
        double x;
        double y;
        double z;
        if (placement != null) {
            x = placement.getX() + 0.5D;
            y = placement.getY();
            z = placement.getZ() + 0.5D;
        } else {
            // Fallback: nothing passable found within MAX_PLACEMENT_ATTEMPTS tries (dense terrain,
            // tight room, etc.) — fall back to the original tight, low-risk offset right next to the
            // corpse rather than silently not spawning at all.
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double dist = 0.5D + level.random.nextDouble() * 1.5D;
            x = corpse.getX() + Math.cos(angle) * dist;
            z = corpse.getZ() + Math.sin(angle) * dist;
            y = corpse.getY() + 0.3D + level.random.nextDouble() * 0.6D;
        }

        fly.moveTo(x, y, z, level.random.nextFloat() * 360.0F, 0.0F);
        fly.finalizeSpawn(level, level.getCurrentDifficultyAt(corpse.blockPosition()),
                MobSpawnType.EVENT, null, null);
        level.addFreshEntity(fly);
        LOGGER.debug("[WhatRemains/Fly] spawned fly {} near corpse {} (stage {}, {} blocks out, crowd={})",
                fly.getId(), corpse.getId(), corpse.getDecayStage(),
                String.format("%.1f", Math.sqrt(fly.distanceToSqr(corpse))), corpse.hasAttractedFlyCrowd());
    }

    /** Tries a handful of random points in an annulus between {@link FlyConfig#MIN_SPAWN_DISTANCE}
     *  and {@code maxDist} around the corpse, at roughly the corpse's own height, and returns the
     *  first one whose block is passable (not a full solid collision shape) — the same "is this
     *  spot open" test already used elsewhere in this codebase. Returns {@code null} if nothing
     *  passable is found within {@link #MAX_PLACEMENT_ATTEMPTS} tries, letting the caller fall back
     *  gracefully rather than embedding a fly inside a wall or floor. Deliberately coarse (one
     *  block check, no real pathing) — same "worth trying, not a full reachability solve"
     *  philosophy as {@code CorpseFlyAccessibility}. */
    private static BlockPos findSafeNearbyPosition(ServerLevel level, CorpseEntity corpse, double maxDist) {
        // Read once for this call rather than once per attempt in the loop below — the value can't
        // change mid-call, and this mirrors the same per-call (not per-attempt, not cached-forever)
        // granularity FlyConfig's javadoc asks for.
        double minDist = FlyConfig.MIN_SPAWN_DISTANCE.get();
        for (int attempt = 0; attempt < MAX_PLACEMENT_ATTEMPTS; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0D;
            double dist = minDist + level.random.nextDouble() * (maxDist - minDist);
            double verticalJitter = level.random.nextDouble() * 1.0D;
            BlockPos candidate = BlockPos.containing(
                    corpse.getX() + Math.cos(angle) * dist,
                    corpse.getY() + 0.5D + verticalJitter,
                    corpse.getZ() + Math.sin(angle) * dist);
            if (!level.getBlockState(candidate).isCollisionShapeFullBlock(level, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    /** Round 17 — replaces the old flat per-stage chance: lower baseline, and now dynamic per
     *  environmental style via {@link #environmentSpawnMultiplier}. This is the "one scout" roll,
     *  used only while nothing is landed yet. */
    private static double seedSpawnChance(CorpseEntity corpse) {
        return baseSpawnChance(corpse.getDecayStage()) * environmentSpawnMultiplier(corpse);
    }

    /** The "reinforcements" roll, used once {@link CorpseEntity#hasAttractedFlyCrowd()} is true —
     *  same base curve, scaled up by {@link FlyConfig#CROWD_JOIN_MULTIPLIER}. */
    private static double crowdJoinSpawnChance(CorpseEntity corpse) {
        return seedSpawnChance(corpse) * FlyConfig.CROWD_JOIN_MULTIPLIER.get();
    }

    /** Base spawn-roll chance per {@code spawnCheckIntervalTicks}
     *  ({@link FlyConfig#SPAWN_CHECK_INTERVAL_TICKS})-tick check, by decay stage, before the
     *  environmental multiplier. Lower across the board than round 17's own hardcoded values —
     *  round 17 itself had already cut a prior shared 0.45 mid/late value that meant a fly was all
     *  but guaranteed within ~11 seconds on average, which read as constant rather than occasional;
     *  round 18 (LB-06) halves round 17's numbers again per the user's explicit "roughly half"
     *  request and moves every non-FRESH/SKELETAL/COLLAPSE stage to a {@link FlyConfig} read (see
     *  the arms below, and {@link FlyConfig}'s javadoc for why those three stages get no key). */
    private static double baseSpawnChance(DecayStage stage) {
        // TESTING ONLY (WhatRemainsConfig.debugFliesIgnoreDecayStage) — same peak chance
        // regardless of stage, so a fresh corpse spawns its own flies immediately for testing
        // rather than needing an existing fly nearby. Must be reverted (config false) before
        // anything ships — see AMFlyCorpseAttractionGoal#attractionRange's matching flag.
        if (WhatRemainsConfig.debugFliesIgnoreDecayStage) {
            return 0.20D;
        }
        return switch (stage) {
            case FRESH -> 0.0D;
            case EARLY_DECAY -> FlyConfig.SPAWN_CHANCE_EARLY_DECAY.get();
            // "specifically decomposing ones" — mid/late decay is still the peak carrion-fly
            // window, just no longer near-certain every single check. Round 18 (LB-06) splits what
            // used to be one shared hardcoded arm/value (0.18) into two independent FlyConfig keys
            // (see FlyConfig's javadoc) so the stage curve is genuinely reshapeable; both currently
            // default equal, so the split alone changes no behaviour.
            case MID_DECAY -> FlyConfig.SPAWN_CHANCE_MID_DECAY.get();
            case LATE_DECAY -> FlyConfig.SPAWN_CHANCE_LATE_DECAY.get();
            // ADVANCED_DECAY is the OLD SKELETAL stage (same fraction/position, renamed — see
            // DecayStage's header comment): still has real flesh remnants, but past the peak
            // carrion-fly window, hence the lower configured rate versus MID_DECAY/LATE_DECAY.
            case ADVANCED_DECAY -> FlyConfig.SPAWN_CHANCE_ADVANCED_DECAY.get();
            // True SKELETAL (bare exoskeleton, no flesh at all) never actually reaches this switch —
            // CorpseFlyAccessibility#isAccessible (checked in trySpawnFlies before baseSpawnChance is
            // ever consulted) already rejects a SKELETAL corpse outright. 0.0D here too, defensively,
            // so this table alone could never spawn a fly onto a bare corpse even if that upstream
            // gate were ever bypassed — mirrors CorpseFlyAccessibility being the single point of
            // truth, not the only one that happens to currently work.
            case SKELETAL, COLLAPSE -> 0.0D;
        };
    }

    /** Round 17 — "make it dynamic per environment type" for the styles that still allow flies at
     *  all (nether/frost/lava-char/ocean are fully excluded upstream by
     *  {@code CorpseFlyAccessibility#isAccessible}, not scaled here). Sun-dried and mineralizing
     *  corpses are still technically decaying, just less appetizing than ordinary rot; a
     *  wither-death corpse's static veining doesn't affect freshness at all. Both multipliers below
     *  are {@link FlyConfig} reads as of round 18 (LB-06): sun-dried flesh
     *  ({@link FlyConfig#DESERT_SPAWN_MULTIPLIER}) is far less appealing to carrion flies than
     *  ordinary rot, and mineralizing/preserved flesh ({@link FlyConfig#CAVE_SPAWN_MULTIPLIER}) is
     *  less so than desert but still noticeably reduced. */
    private static double environmentSpawnMultiplier(CorpseEntity corpse) {
        if (corpse.getScorchLevel() >= ENVIRONMENT_MULTIPLIER_THRESHOLD
                && "desert_sun".equals(corpse.getScorchStyle())) {
            return FlyConfig.DESERT_SPAWN_MULTIPLIER.get();
        }
        if (corpse.getCalcifyLevel() >= ENVIRONMENT_MULTIPLIER_THRESHOLD) {
            return FlyConfig.CAVE_SPAWN_MULTIPLIER.get();
        }
        return 1.0D;
    }
}
