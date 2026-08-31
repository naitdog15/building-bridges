package com.temog.notminelegacy.buildingbridges.compat.naturalist;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.animal.Bee;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;

/**
 * Bears — wild OR tamed — raid nearby beehives/bee nests that have honey. It is an instinct,
 * not a tamed/wild distinction: even a tamed bear will wreck a player's apiary, which is the
 * intended reason to keep bears away from bee farms.
 *
 * Fix over the naive emptyAllLivingFromHive approach: that call fails silently when the
 * bear is blocking all spawn positions around the hive, leaving bees stored — they then
 * vanish when the block is destroyed. Instead we:
 *   1. Remove the block first (clears the obstruction)
 *   2. Spawn bees manually in an evenly-spaced ring around the hive center
 *   3. Anger every spawned bee + any already flying nearby at the bear
 *   4. Drop honeycomb (proportional to honey level) for DevourHoneyGoal to pick up
 *
 * While at the hive the bear drives the right-paw "fetch/scavenge" animation via the synced
 * IS_RAIDING flag (adult: BearModel mixin; cub: BabyBearModel) and is marked honeyed
 * ({@link IBearTameCompanion#buildingbridges$triggerHoneyed()}) so the honey overlay/texture
 * shows the instant the raid lands rather than only after it re-eats the dropped comb.
 *
 * Temper gate (applies to wild and tamed alike): GENTLE bears (temper 1) are too timid and
 * only pick up dropped items; CALM+ (temper >= 2) raid. Cubs bypass the temper gate (they
 * always report temper 1) but — being small, while keeping the full adult bounding box, so the
 * engine would otherwise let them "lean up" to a high wall hive — only raid hives at their own
 * level (±1) with a complete navigation path.
 *
 * Discovery + performance: a wide 16-block horizontal / 6-block vertical search re-scanned
 * every 10–20 s. The scan does NOT walk every block in that volume — {@link #findNearestBlock()}
 * is overridden to iterate only the loaded chunks' block-entity lists (beehives/nests are
 * {@link BeehiveBlockEntity}s and are sparse), so a wider, more frequent search stays cheap.
 */
public class NaturalistBearBeehiveRaidGoal extends MoveToBlockGoal {

    private static final int    SEARCH_RANGE      = 16;
    private static final int    VERT_RANGE        = 6;
    private static final int    DWELL_TICKS       = 60;
    /** Reach to start the dwell. Must be generous enough to cover bears blocked by other bears or
     *  by a tree trunk column: a bee nest at Y+1 one block sideways from where the bear stands
     *  puts the hive bottom-center ~2.2 blocks away. 2.5 covers that geometry comfortably and
     *  lets multiple bears spread around the hive instead of crowding a single adjacent tile. */
    private static final double ACCEPTED_DIST     = 2.5;
    /** Cubs are gated to hives within ±1 Y by cubCanReachHive(); 2.0 is sufficient. */
    private static final double CUB_ACCEPTED_DIST = 2.0;
    private static final double BEE_RADIUS        = 14.0;
    /** Ticks in the navigation phase (before dwell) before giving up and blacklisting the hive. */
    private static final int    APPROACH_TIMEOUT  = 120;
    /** Ticks to keep a hive on the skip list before allowing a retry. */
    private static final int    SKIP_DURATION     = 300;

    private final PathfinderMob bear;
    private final IBearTameCompanion tame;
    // Sound events cached at construction so playRaidSound() makes no registry lookups per call.
    private final SoundEvent soundSniff;
    private final SoundEvent soundEat;
    private int     dwellTicks;
    private boolean raided;
    /** Hives this bear has given up on: position → bear.tickCount when blacklisted. Expires after SKIP_DURATION. */
    private final Map<BlockPos, Integer> skippedHives = new HashMap<>();
    private int     approachTicks;
    private boolean timedOut;

    @SuppressWarnings("removal")
    public NaturalistBearBeehiveRaidGoal(PathfinderMob bear) {
        super(bear, 1.0D, SEARCH_RANGE, VERT_RANGE);
        this.bear = bear;
        this.tame = (IBearTameCompanion) bear;
        this.soundSniff = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("naturalist", "entity.bear.sniff"));
        this.soundEat   = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("naturalist", "entity.bear.eat"));
    }

    // ------------------------------------------------------------------ //

    @Override
    protected int nextStartTick(PathfinderMob mob) {
        // 10–20 s between block scans — the vanilla MoveToBlockGoal default cadence, so bears
        // re-scan often and find a honey-bearing hive soon after one comes into range.
        return 200 + mob.getRandom().nextInt(200);
    }

    @Override
    public boolean canUse() {
        if (bear.getTarget() != null) return false;
        // GENTLE bears are too timid — they only pick up dropped items. Applies to wild AND tamed
        // (raiding is an instinct, not a tame/wild distinction). Cubs (forced temper 1) bypass this
        // gate, mirroring DevourHoneyGoal / GroundFoodGoal.
        if (!bear.isBaby()
                && BearTemper.fromValue(tame.buildingbridges$getTemper()).isBelow(BearTemper.CALM)) {
            return false;
        }
        if (!super.canUse()) return false;
        // Cubs are visually tiny but keep the full adult bounding box, so MoveToBlockGoal's
        // generous reach sphere would let them "lean up" to a high wall hive and the pathfinder
        // is never consulted. Impose the design rule explicitly: a cub raids only a hive near
        // its own level with a complete navigation path.
        if (bear.isBaby() && !cubCanReachHive()) return false;
        return true;
    }

    /** Cub-only reach gate: hive must be at the cub's level (±1) and fully pathable. */
    private boolean cubCanReachHive() {
        if (Math.abs(blockPos.getY() - bear.getBlockY()) > 1) return false;
        Path path = bear.getNavigation().createPath(blockPos, 1);
        return path != null && path.canReach();
    }

    @Override
    public boolean canContinueToUse() {
        if (timedOut) return false;
        if (bear.getTarget() != null) return false;
        if (raided) return false;
        // During the dwell phase the bear is already at the hive: bypass super, which returns
        // !isReachedTarget() = false the moment the bear arrives and would stop the goal
        // before a single dwell tick runs.
        if (isNearTarget()) return true;
        return super.canContinueToUse();
    }

    @Override
    public double acceptedDistance() {
        return bear.isBaby() ? CUB_ACCEPTED_DIST : ACCEPTED_DIST;
    }

    @Override
    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.BEEHIVES)) return false;
        if (!state.hasProperty(BeehiveBlock.HONEY_LEVEL)) return false;
        return state.getValue(BeehiveBlock.HONEY_LEVEL) >= 1;
    }

    /**
     * Cheap replacement for the vanilla dense spiral scan. Beehives and bee nests are
     * {@link BeehiveBlockEntity}s, and block entities are sparse, so we walk only the loaded
     * chunks overlapping the search box and test their block-entity positions — a few dozen
     * checks — instead of getBlockState on every block in the ~16×16×6 volume (thousands).
     * Picks the nearest honey-bearing hive. Never force-loads a chunk (getChunkNow), so a hive
     * in an unloaded chunk is simply skipped.
     */
    @Override
    protected boolean findNearestBlock() {
        Level level = bear.level();
        BlockPos origin = bear.blockPosition();
        int minCX = (origin.getX() - SEARCH_RANGE) >> 4;
        int maxCX = (origin.getX() + SEARCH_RANGE) >> 4;
        int minCZ = (origin.getZ() - SEARCH_RANGE) >> 4;
        int maxCZ = (origin.getZ() + SEARCH_RANGE) >> 4;

        // Expire stale skip entries before scanning.
        int now = bear.tickCount;
        skippedHives.entrySet().removeIf(e -> now - e.getValue() >= SKIP_DURATION);

        BlockPos best = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int cx = minCX; cx <= maxCX; cx++) {
            for (int cz = minCZ; cz <= maxCZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue; // unloaded — don't force-load
                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                    if (!(entry.getValue() instanceof BeehiveBlockEntity)) continue;
                    BlockPos pos = entry.getKey();
                    if (Math.abs(pos.getX() - origin.getX()) > SEARCH_RANGE) continue;
                    if (Math.abs(pos.getZ() - origin.getZ()) > SEARCH_RANGE) continue;
                    if (Math.abs(pos.getY() - origin.getY()) > VERT_RANGE)   continue;
                    if (!bear.isWithinRestriction(pos)) continue;
                    if (!isValidTarget(level, pos)) continue;
                    if (skippedHives.containsKey(pos)) continue;
                    double distSq = bear.distanceToSqr(Vec3.atCenterOf(pos));
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        best = pos.immutable();
                    }
                }
            }
        }

        if (best == null) return false;
        this.blockPos = best;
        return true;
    }

    // ------------------------------------------------------------------ //

    @Override
    public void start() {
        dwellTicks    = 0;
        raided        = false;
        approachTicks = 0;
        timedOut      = false;
        super.start();
    }

    @Override
    public void stop() {
        // Always clear the scavenge animation when the goal ends (interrupted or finished).
        tame.buildingbridges$setRaiding(false);
        // Timed out approaching → blacklist the hive so this bear skips it for SKIP_DURATION ticks.
        if (timedOut && !blockPos.equals(BlockPos.ZERO)) {
            skippedHives.put(blockPos, bear.tickCount);
        }
        // Skip the 20–40 s rescan cooldown ONLY when combat interrupted the raid — so the bear
        // re-evaluates and returns to the undamaged hive immediately after the fight ends.
        // If the bear was merely blocked by other bears (target == null), keep the normal
        // cooldown; resetting to 0 causes an immediate retry loop with multiple bears.
        if (!raided && bear.getTarget() != null) {
            this.nextStartTick = 0;
        }
        dwellTicks    = 0;
        raided        = false;
        approachTicks = 0;
        timedOut      = false;
        super.stop();
    }

    @Override
    public void tick() {
        if (!raided && isNearTarget()) {
            // Dwell phase: bear is at the hive. Don't call super.tick() here — MoveToBlockGoal
            // would try to re-path to a block we're already adjacent to, causing visible jitter.
            approachTicks = 0;
            bear.getNavigation().stop(); // hold position while pawing
            bear.getLookControl().setLookAt(
                blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5, 30f, 30f);
            tame.buildingbridges$setRaiding(true);
            if (++dwellTicks >= DWELL_TICKS) {
                raidHive();
            } else {
                tickScratch();
            }
        } else {
            // Approach phase: let MoveToBlockGoal handle navigation.
            super.tick();
            tame.buildingbridges$setRaiding(false);
            if (!raided && ++approachTicks >= APPROACH_TIMEOUT) {
                timedOut = true;
            }
        }
    }

    /**
     * Called every tick during the dwell phase (ticks 1–19). The right-paw scavenge motion
     * is driven continuously by the IS_RAIDING flag (set in {@link #tick()}); this adds the
     * block-crack particles every 5 ticks and bear sniff/eat sounds at key moments.
     */
    private void tickScratch() {
        // Block-crack particles — fires at ticks 1, 6, 11, 16.
        if (dwellTicks % 5 == 1 && bear.level() instanceof ServerLevel sl) {
            BlockState state = sl.getBlockState(blockPos);
            if (!state.isAir()) {
                sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    blockPos.getX() + 0.5, blockPos.getY() + 0.6, blockPos.getZ() + 0.5,
                    8, 0.3, 0.25, 0.3, 0.08);
            }
        }

        // Sounds spread across the 60-tick dwell: sniff at entry, sniff mid-dig, eat twice.
        if      (dwellTicks == 1)  playRaidSound(soundSniff, 0.85f);
        else if (dwellTicks == 20) playRaidSound(soundSniff, 0.9f);
        else if (dwellTicks == 38) playRaidSound(soundEat,   0.95f);
        else if (dwellTicks == 54) playRaidSound(soundEat,   1.0f);
    }

    private void playRaidSound(SoundEvent sound, float volume) {
        if (sound == null) return;
        bear.level().playSound(null, bear.blockPosition(), sound, SoundSource.NEUTRAL,
            volume, 0.8f + bear.getRandom().nextFloat() * 0.4f);
    }

    private boolean isNearTarget() {
        BlockPos target = getMoveToTarget();
        if (target.equals(BlockPos.ZERO)) return false;
        double d = acceptedDistance();
        // Avoid Vec3 allocation: atBottomCenterOf = (x+0.5, y, z+0.5)
        return bear.distanceToSqr(target.getX() + 0.5, target.getY(), target.getZ() + 0.5) <= d * d;
    }

    // ------------------------------------------------------------------ //

    private void raidHive() {
        if (!(bear.level() instanceof ServerLevel sl)) { raided = true; return; }

        BlockState state = sl.getBlockState(blockPos);
        if (!state.is(BlockTags.BEEHIVES) || !state.hasProperty(BeehiveBlock.HONEY_LEVEL)) {
            raided = true; return;
        }
        int honeyLevel = state.getValue(BeehiveBlock.HONEY_LEVEL);
        if (honeyLevel < 1) { raided = true; return; }
        if (!sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) { raided = true; return; }

        Vec3 hiveCenter = Vec3.atCenterOf(blockPos);

        // Remove block FIRST — clears any obstruction so spawned bees have room.
        sl.removeBlock(blockPos, false);

        // Honeycombs proportional to honey level, capped at 3.
        bear.spawnAtLocation(new ItemStack(Items.HONEYCOMB, Math.min(honeyLevel, 3)));
        // Mark the bear so DevourHoneyGoal suppresses taming when it eats this honey.
        // Item-entity NBT is unreliable (stacks merge and lose tags); a bear-side flag is not.
        tame.buildingbridges$markWildHoney();
        // The bear just buried its snout in the comb — apply the honey overlay/texture now
        // (adult: bear_honey.png + snout layer; cub: CubHoneyOverlayLayer via the synced flag)
        // instead of waiting for it to re-collect and eat the dropped honeycomb.
        tame.buildingbridges$triggerHoneyed();

        // Spawn 1–3 bees in a ring around the hive center, evenly spaced.
        // This bypasses the emptyAllLivingFromHive position-blocking problem entirely.
        int beesToSpawn = 1 + bear.getRandom().nextInt(Math.min(honeyLevel, 3));
        for (int i = 0; i < beesToSpawn; i++) {
            Bee bee = EntityType.BEE.create(sl);
            if (bee == null) continue;
            double angle = (2.0 * Math.PI * i) / beesToSpawn;
            bee.moveTo(
                hiveCenter.x + Math.cos(angle) * 1.5,
                hiveCenter.y + 0.5,
                hiveCenter.z + Math.sin(angle) * 1.5,
                (float) Math.toDegrees(angle), 0f
            );
            sl.addFreshEntity(bee);
            angerBee(bee);
        }

        // Also enrage any bees already flying nearby (foragers that weren't inside).
        sl.getEntitiesOfClass(Bee.class,
            AABB.ofSize(hiveCenter, BEE_RADIUS * 2, 8.0, BEE_RADIUS * 2),
            b -> !b.isDeadOrDying()
        ).forEach(this::angerBee);

        raided = true;
    }

    private void angerBee(Bee bee) {
        ((NeutralMob) bee).setPersistentAngerTarget(bear.getUUID());
        ((NeutralMob) bee).startPersistentAngerTimer();
        bee.setTarget(bear);
    }
}
