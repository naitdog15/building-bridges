package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Feature 1 (bed hiding) — plan §1/§4.1 "Store"/"Release"/"Destroy eject". Owns the on-disk
 * representation (a {@code BedBlockEntity}'s {@link BlockEntity#getPersistentData()} list, the
 * "container-reserve style" the plan specifies: serialize-and-{@code discard()}, no live hidden
 * entity) plus every release path back out of it. {@link CockroachBedHide} is the caller-facing
 * orchestrator (scan/zone-choice/cooldown gating); this class only ever touches one bed half's own
 * entry list at a time — cross-half concerns (population summed over both halves, finding the
 * partner half) live in {@link CockroachBedHide}.
 */
public final class CockroachBedReserve {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String RESERVE_KEY = "BuildingBridgesCockroachBedReserve";
    private static final String ENTITY_KEY = "Entity";
    private static final String ZONE_KEY = "Zone";
    private static final String ENTRY_TIME_KEY = "EntryTime";
    private static final String RELEASE_AT_KEY = "ReleaseAt";
    private static final String AGE_KEY = "Age";
    private static final ResourceLocation ALEX_COCKROACH = new ResourceLocation("alexsmobs", "cockroach");

    // Floor-cell collision probe — plan §4.1 "the floor cell search mirrors findReleasePosition":
    // the same 0.4 (width) x 0.35 (height) box CockroachContainerReserve#findReleasePosition uses.
    private static final double HALF_ROACH_WIDTH = 0.2D;
    private static final double ROACH_HEIGHT = 0.35D;

    // Release physics (plan §1 "Sleep eject" + "Dwell exit"). IN pops straight up off the mattress;
    // UNDER (and the pending-removal/destroy path, which has no live "standing on the mattress" cue
    // to re-derive) scurries sideways away from the half's centre. Frantic (sleep/destroy) numbers
    // are the plan's own; the dwell pass's "gentle push 0.08" is deliberately much smaller and applies
    // uniformly to whichever zone is being released — unlike containers, a dwell-released roach still
    // gets *some* nudge rather than standing frozen at its release point.
    private static final double IN_RELEASE_Y_OFFSET = 0.5625D;
    private static final double IN_FRANTIC_HORIZONTAL_TOSS = 0.3D;
    private static final double IN_FRANTIC_VERTICAL_TOSS = 0.25D;
    private static final double GENTLE_PUSH = 0.08D;
    private static final double FRANTIC_PUSH_SCALE = 0.35D;
    private static final double EPSILON = 1.0E-4D;

    private static final int BED_ENTRY_PARTICLE_COUNT = 6;
    private static final float BED_ENTRY_SOUND_VOLUME = 0.6F;
    private static final float BED_ENTRY_IN_PITCH = 1.2F;
    private static final float BED_ENTRY_DEFAULT_PITCH = 1.0F;

    // Re-entry cooldown — plan §1 "not on the re-entry cooldown (100 ticks after any release,
    // per-level Map<Long, Long> keyed on both halves, size-capped like
    // BUILDINGBRIDGES_CONTAINER_ENTRY_LOCKS)". Same shape as CockroachGapNavigation's own
    // markContainerExited/isContainerReentryOnCooldown pair, kept separate since beds are a distinct
    // reservation system with their own window (vs. containers' 60).
    //
    // Widened from the plan's literal 100 to 140: a sleep-released roach gets
    // setLastHurtByMob(sleeper), and vanilla LivingEntity clears that ~100 ticks after the tick it
    // was stamped (LivingEntity#tick: "this.tickCount - this.lastHurtByMobTimestamp > 100"). With
    // an equal 100-tick cooldown, both windows expire on the very same tick, and there's a tick
    // where the cooldown has JUST lifted (elapsed >= 100) while the roach is STILL in its
    // emergency window (elapsed <= 100) — CockroachGapNavigation#isEmergencyContainerShelter is
    // still true, so the shelter search can re-pick and re-enter the SAME bed it was just kicked
    // out of before the panic that was supposed to send it fleeing has even worn off. 140 ticks
    // clears the emergency window (and PanicGoal's own "flee" cause) well before the bed becomes
    // reachable again.
    private static final int REENTRY_COOLDOWN_TICKS = 140;
    private static final int REENTRY_COOLDOWN_CACHE_LIMIT = 512;
    private static final Map<String, Long> REENTRY_COOLDOWN_TIMES = new HashMap<>();

    // Pending-removal queue (plan §1 "Destroy eject") — CockroachBedHide#onBedRemoved copies a
    // half's entry list out of its BlockEntity at onRemove's HEAD, before the block (and BE) is
    // actually gone, and hands it here; CockroachBedEventHandler drains this the very next server
    // tick. Bounded the same way CockroachSpiderEventHandler's own pending-scan queues are: a hard
    // cap plus a once-per-breach warning, sized generously since draining happens every tick (see
    // #drainPendingReleases) so this can never accumulate in ordinary play — only a scenario that
    // destroys thousands of beds within a single tick would ever approach it.
    private static final int MAX_PENDING_BED_RELEASE_GROUPS = 4096;
    private static final Map<ResourceKey<Level>, List<PendingBedRelease>> PENDING_REMOVAL_RELEASES = new HashMap<>();
    private static boolean pendingCapWarningLogged = false;

    private CockroachBedReserve() {
    }

    /** Storage-side zone, mirrored 1:1 into NBT as {@link #ZONE_KEY} (plan §1 "Zones"). */
    public enum BedZone {
        IN,
        UNDER
    }

    private record PendingBedRelease(BlockPos pos, ListTag entries) {
    }

    /**
     * Plan §1 "Store". Serializes {@code roach} into {@code halfPos}'s own entry list and discards
     * it — no live hidden entity ever exists. Returns {@code false} (roach untouched) if the half has
     * no BlockEntity or its own population is already at {@link CockroachConfig#BED_MAX_POPULATION} —
     * the same defensive re-check {@code CockroachContainerReserve#store} does even though callers
     * (via {@code CockroachBedHide#isHideableBed}) already filtered on this.
     */
    public static boolean store(ServerLevel level, BlockPos halfPos, Mob roach, BedZone zone) {
        BlockEntity blockEntity = level.getBlockEntity(halfPos);
        if (blockEntity == null) {
            return false;
        }
        CompoundTag data = blockEntity.getPersistentData();
        ListTag reserve = data.getList(RESERVE_KEY, Tag.TAG_COMPOUND);
        if (reserve.size() >= CockroachConfig.BED_MAX_POPULATION.get()) {
            return false;
        }

        // FIRST, per plan: NoGravity must never reach this entry's NBT (a climbing/flying roach
        // that got scooped into a bed mid-alt-mode would otherwise re-emerge weightless).
        ((CockroachMovementState) roach).buildingbridges$forceWalk();

        CompoundTag entityTag = new CompoundTag();
        roach.saveWithoutId(entityTag);
        ResourceLocation typeId = EntityType.getKey(roach.getType());
        if (typeId != null) {
            entityTag.putString("id", typeId.toString());
        }
        entityTag.remove("UUID");
        entityTag.remove("Pos");
        entityTag.remove("Motion");

        CompoundTag entry = new CompoundTag();
        entry.put(ENTITY_KEY, entityTag);
        entry.putString(ZONE_KEY, zone.name());
        long now = level.getGameTime();
        entry.putLong(ENTRY_TIME_KEY, now);
        entry.putLong(RELEASE_AT_KEY, now + rollDwellTicks(level));
        reserve.add(entry);
        data.put(RESERVE_KEY, reserve);
        markChanged(level, halfPos, blockEntity);

        CockroachBedReserveData.get(level).register(halfPos);
        playEntryEffects(level, halfPos, zone);
        roach.discard();
        return true;
    }

    /** {@code rand[bedHideMinTicks, bedHideMaxTicks]} — plan §3.1 footnote: swapped at the use site
     *  if the endgame-tuned max ever ends up below the min. */
    private static long rollDwellTicks(ServerLevel level) {
        int min = CockroachConfig.BED_HIDE_MIN_TICKS.get();
        int max = CockroachConfig.BED_HIDE_MAX_TICKS.get();
        if (max < min) {
            int swap = min;
            min = max;
            max = swap;
        }
        return max > min ? min + level.random.nextInt(max - min + 1) : min;
    }

    /** This half's own reserved count — {@code CockroachBedHide#countBedCockroaches} sums this
     *  across both halves. */
    public static int count(Level level, BlockPos halfPos) {
        BlockEntity blockEntity = level.getBlockEntity(halfPos);
        return blockEntity == null ? 0 : getReserve(blockEntity).size();
    }

    /**
     * Plan §1 "Sleep eject". Rolls each entry's own zone chance independently and releases the ones
     * that hit — applying the baby catch-up (see {@link #applyBabyCatchUp}) to each one first, same
     * as {@link #releaseDue} — and every released roach gets {@code setLastHurtByMob(sleeper)} (D4
     * — a frantic, not a damaging, release). Stamps the re-entry cooldown on both halves if anything
     * was released.
     *
     * @return how many entries were released.
     */
    public static int releaseForSleep(ServerLevel level, BlockPos halfPos, LivingEntity sleeper) {
        BlockEntity blockEntity = level.getBlockEntity(halfPos);
        if (blockEntity == null) {
            return 0;
        }
        ListTag reserve = getReserve(blockEntity);
        if (reserve.isEmpty()) {
            return 0;
        }

        int released = 0;
        for (int i = reserve.size() - 1; i >= 0; i--) {
            CompoundTag entry = reserve.getCompound(i);
            BedZone zone = zoneOf(entry);
            double chance = zone == BedZone.IN
                    ? CockroachConfig.BED_IN_SLEEP_EJECT_CHANCE.get()
                    : CockroachConfig.BED_UNDER_SLEEP_EJECT_CHANCE.get();
            if (chance < 1.0D && level.random.nextDouble() >= chance) {
                continue;
            }
            applyBabyCatchUp(entry, level.getGameTime());
            LivingEntity releasedRoach = releaseEntry(level, halfPos, entry, true);
            reserve.remove(i);
            released++;
            if (releasedRoach != null) {
                releasedRoach.setLastHurtByMob(sleeper);
            }
        }

        if (released > 0) {
            blockEntity.getPersistentData().put(RESERVE_KEY, reserve);
            markChanged(level, halfPos, blockEntity);
            stampReentryCooldownBothHalves(level, halfPos);
        }
        return released;
    }

    /**
     * Plan §1 "Dwell exit". Releases at most {@code maxReleases} entries whose {@code ReleaseAt} has
     * come due, gentle (non-frantic), applying the baby catch-up rule to each one released.
     *
     * @return the number of entries still left in {@code halfPos}'s own list afterwards — {@code 0}
     *         tells {@link CockroachBedEventHandler} to untrack this position.
     */
    public static int releaseDue(ServerLevel level, BlockPos halfPos, long gameTime, int maxReleases) {
        BlockEntity blockEntity = level.getBlockEntity(halfPos);
        if (blockEntity == null) {
            return 0;
        }
        ListTag reserve = getReserve(blockEntity);
        if (reserve.isEmpty()) {
            return 0;
        }

        int released = 0;
        for (int i = reserve.size() - 1; i >= 0 && released < maxReleases; i--) {
            CompoundTag entry = reserve.getCompound(i);
            if (entry.getLong(RELEASE_AT_KEY) > gameTime) {
                continue;
            }
            applyBabyCatchUp(entry, gameTime);
            releaseEntry(level, halfPos, entry, false);
            reserve.remove(i);
            released++;
        }

        if (released > 0) {
            blockEntity.getPersistentData().put(RESERVE_KEY, reserve);
            markChanged(level, halfPos, blockEntity);
            stampReentryCooldownBothHalves(level, halfPos);
        }
        return reserve.size();
    }

    /** Plan §1 "Dwell exit" baby catch-up: {@code Age = min(0, Age + (now - EntryTime))}, applied
     *  once at release rather than incrementally (beds have no per-tick maintenance pass to do it
     *  as containers do). No-op for a non-baby (non-negative Age) entry.
     *
     *  <p>The rationale — a hidden bed has no ticking pass, so the growth its {@code Age} would
     *  have accrued has to be caught up in one shot at release — applies identically no matter
     *  which of the three release paths ends the hide, so {@link #releaseForSleep} and
     *  {@link #drainPendingReleases} call this too, not just {@link #releaseDue}: otherwise a baby
     *  hidden long enough to have grown up emerges an adult only if the dwell timer happens to fire
     *  first, and stays a baby if a sleeper or a broken bed ejects it one tick earlier instead —
     *  same hidden duration, different outcome purely from which trigger won the race. */
    private static void applyBabyCatchUp(CompoundTag entry, long gameTime) {
        CompoundTag entityTag = entry.getCompound(ENTITY_KEY);
        int age = entityTag.getInt(AGE_KEY);
        if (age >= 0) {
            return;
        }
        long elapsed = Math.max(0L, gameTime - entry.getLong(ENTRY_TIME_KEY));
        int elapsedTicks = (int) Math.min((long) Integer.MAX_VALUE, elapsed);
        entityTag.putInt(AGE_KEY, Math.min(0, age + elapsedTicks));
    }

    /**
     * Plan §1 "Destroy eject" half 1: called from {@code CockroachBedHide#onBedRemoved} while the
     * removed half's BlockEntity still exists (HEAD of {@code onRemove}). Queues a detached copy of
     * its entry list for {@link #drainPendingReleases} to release next tick — the BlockEntity itself
     * is about to disappear along with the block, so nothing here mutates it or needs to.
     */
    public static void queuePendingRelease(ServerLevel level, BlockPos pos, ListTag entries) {
        if (entries.isEmpty()) {
            return;
        }
        List<PendingBedRelease> pending = PENDING_REMOVAL_RELEASES.computeIfAbsent(level.dimension(), key -> new ArrayList<>());
        if (pending.size() >= MAX_PENDING_BED_RELEASE_GROUPS) {
            if (!pendingCapWarningLogged) {
                LOGGER.warn("CockroachBedReserve: MAX_PENDING_BED_RELEASE_GROUPS ({}) reached; a bed "
                                + "destroyed at {} in {} will not release its hidden cockroaches",
                        MAX_PENDING_BED_RELEASE_GROUPS, pos, level.dimension().location());
                pendingCapWarningLogged = true;
            }
            return;
        }
        pending.add(new PendingBedRelease(pos.immutable(), entries));
        // Back under the cap with room to spare — a future breach is a distinct event worth its own
        // warning (mirrors CockroachSpiderEventHandler's capWarningLogged reset).
        pendingCapWarningLogged = false;
    }

    /**
     * Plan §1 "Destroy eject" half 2: {@link CockroachBedEventHandler#onServerTick} drains this for
     * every level, every tick, before the dwell pass — so a queued release is never more than one
     * tick late. Every entry releases frantic, no chance roll, with the baby catch-up (see
     * {@link #applyBabyCatchUp}) applied first, same as {@link #releaseDue}/{@link #releaseForSleep}.
     */
    public static void drainPendingReleases(ServerLevel level) {
        List<PendingBedRelease> pending = PENDING_REMOVAL_RELEASES.remove(level.dimension());
        if (pending == null || pending.isEmpty()) {
            return;
        }
        long gameTime = level.getGameTime();
        for (PendingBedRelease queued : pending) {
            ListTag entries = queued.entries();
            for (int i = 0; i < entries.size(); i++) {
                CompoundTag entry = entries.getCompound(i);
                applyBabyCatchUp(entry, gameTime);
                releaseEntry(level, queued.pos(), entry, true);
            }
        }
    }

    /** Read-only copy of {@code blockEntity}'s own entry list, detached from its persistent data —
     *  used by {@code CockroachBedHide#onBedRemoved} to hand {@link #queuePendingRelease} a list
     *  that survives the BlockEntity itself being discarded moments later. */
    public static ListTag copyReserve(BlockEntity blockEntity) {
        return getReserve(blockEntity).copy();
    }

    /**
     * Recreates the stored roach and places it per its zone, applying either a frantic toss/scurry
     * (sleep/destroy releases) or a small gentle nudge (the dwell pass) away from {@code halfPos}.
     * Returns the released entity, or {@code null} if it failed to recreate (matches {@code
     * CockroachContainerReserve}'s own {@code alexsmobs:cockroach} fallback).
     */
    private static LivingEntity releaseEntry(ServerLevel level, BlockPos halfPos, CompoundTag entry, boolean frantic) {
        Optional<Entity> created = EntityType.create(entry.getCompound(ENTITY_KEY), level);
        Entity entity = created.orElseGet(() -> {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            EntityType<?> fallbackType = ForgeRegistries.ENTITY_TYPES.containsKey(ALEX_COCKROACH)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(ALEX_COCKROACH) : null;
            return fallbackType == null ? null : fallbackType.create(level);
        });
        if (!(entity instanceof LivingEntity cockroach)) {
            return null;
        }

        Vec3 spawnPos;
        Vec3 push;
        if (zoneOf(entry) == BedZone.IN) {
            spawnPos = new Vec3(halfPos.getX() + 0.5D, halfPos.getY() + IN_RELEASE_Y_OFFSET, halfPos.getZ() + 0.5D);
            double angle = level.random.nextDouble() * (Math.PI * 2.0D);
            double horizontal = frantic ? IN_FRANTIC_HORIZONTAL_TOSS : GENTLE_PUSH;
            double vertical = frantic ? IN_FRANTIC_VERTICAL_TOSS : 0.0D;
            push = new Vec3(Math.cos(angle) * horizontal, vertical, Math.sin(angle) * horizontal);
        } else {
            // Reference point is the half itself, not the (not-yet-placed) entity — a freshly
            // EntityType#create'd entity has whatever transient position it defaulted to, since
            // "Pos" was stripped before storage; findFloorNeighborCell only needs *a* free cell
            // beside the half, not one nearest to a meaningless pre-moveTo position.
            BlockPos cell = findFloorNeighborCell(level, halfPos, Vec3.atCenterOf(halfPos));
            spawnPos = cell != null
                    ? Vec3.atBottomCenterOf(cell)
                    : new Vec3(halfPos.getX() + 0.5D, halfPos.getY() + 1.0D, halfPos.getZ() + 0.5D);
            double dx = spawnPos.x - (halfPos.getX() + 0.5D);
            double dz = spawnPos.z - (halfPos.getZ() + 0.5D);
            double scale = (frantic ? FRANTIC_PUSH_SCALE : GENTLE_PUSH) / Math.max(Math.sqrt(dx * dx + dz * dz), EPSILON);
            push = new Vec3(dx * scale, 0.0D, dz * scale);
        }

        cockroach.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, level.random.nextFloat() * 360.0F, 0.0F);
        cockroach.setDeltaMovement(push);
        level.addFreshEntity(cockroach);
        return cockroach;
    }

    /**
     * Plan §1 H5f's "floor-level free neighbour cell closest to {@code from}" — shared by {@code
     * CockroachBedHide#pathTargetFor} (nearest to the seeking mob), {@code
     * CockroachBedHide#isHideableBed} (existence-only probe) and {@link #releaseEntry}'s UNDER
     * placement. Mirrors {@code CockroachContainerReserve#findReleasePosition}'s box (0.4 x 0.35,
     * no fluid) but the plan's narrower dy range (0..1, not 0..2) and direction order (the four
     * horizontal neighbours only, no preferred face).
     */
    public static BlockPos findFloorNeighborCell(Level level, BlockPos halfPos, Vec3 from) {
        BlockPos nearest = null;
        double nearestDistSq = Double.MAX_VALUE;
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos base = halfPos.relative(direction);
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos candidate = base.above(dy);
                if (!isFreeFloorCell(level, candidate)) {
                    continue;
                }
                double distSq = candidate.distToCenterSqr(from);
                if (distSq < nearestDistSq) {
                    nearestDistSq = distSq;
                    nearest = candidate.immutable();
                }
            }
        }
        return nearest;
    }

    private static boolean isFreeFloorCell(Level level, BlockPos candidate) {
        double cx = candidate.getX() + 0.5D;
        double cz = candidate.getZ() + 0.5D;
        AABB bounds = new AABB(cx - HALF_ROACH_WIDTH, candidate.getY(), cz - HALF_ROACH_WIDTH,
                cx + HALF_ROACH_WIDTH, candidate.getY() + ROACH_HEIGHT, cz + HALF_ROACH_WIDTH);
        return level.noCollision(bounds) && level.getFluidState(candidate).isEmpty();
    }

    /** Plan §1 Store step 6: 6 wool block particles + {@code WOOL_STEP} at 0.6 volume, 1.2 pitch
     *  for IN.
     *
     *  <p>Fix-pass 2026-09-27 (§3 "BED PARTICLE"): the particle used to come from the bed's own
     *  {@code BlockState} — a real vanilla state has a real particle icon, but nekomas-fixed's
     *  1.20.1 bed blockstates ({@code assets/minecraft/blockstates/<color>_bed.json}) point their
     *  {@code messy=false} variants at models that do not exist ({@code
     *  minecraft:block/<color>_bed_head/foot}), so every vanilla bed's particle icon resolves to
     *  the black-and-magenta missing-texture sprite. That is a pack-wide NF bug (flagged for the
     *  owner, not fixed here — see FIX-PLAN.md §3.3); this class instead sidesteps it by building
     *  the particle from the bed colour's wool block, matching NF's own {@code messy=true} bed
     *  models, which already use {@code "particle": "minecraft:block/<color>_wool"}. A non-{@link
     *  BedBlock} hideable bed (if one is ever added) keeps its own block state's particle. */
    private static void playEntryEffects(ServerLevel level, BlockPos halfPos, BedZone zone) {
        BlockState state = level.getBlockState(halfPos);
        BlockState particleState = state.getBlock() instanceof BedBlock bed
                ? woolFor(bed.getColor()).defaultBlockState()
                : state;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, particleState),
                halfPos.getX() + 0.5D, halfPos.getY() + 0.5D, halfPos.getZ() + 0.5D,
                BED_ENTRY_PARTICLE_COUNT, 0.35D, 0.25D, 0.35D, 0.02D);
        float pitch = zone == BedZone.IN ? BED_ENTRY_IN_PITCH : BED_ENTRY_DEFAULT_PITCH;
        level.playSound(null, halfPos, SoundEvents.WOOL_STEP, SoundSource.BLOCKS, BED_ENTRY_SOUND_VOLUME, pitch);
    }

    /** The wool block matching {@code color}, for {@link #playEntryEffects}'s particle state. An
     *  exhaustive switch over every {@link DyeColor} constant (no {@code default}), so any future
     *  addition to the enum is a compile error here rather than a silent fallback. */
    private static Block woolFor(DyeColor color) {
        return switch (color) {
            case WHITE -> Blocks.WHITE_WOOL;
            case ORANGE -> Blocks.ORANGE_WOOL;
            case MAGENTA -> Blocks.MAGENTA_WOOL;
            case LIGHT_BLUE -> Blocks.LIGHT_BLUE_WOOL;
            case YELLOW -> Blocks.YELLOW_WOOL;
            case LIME -> Blocks.LIME_WOOL;
            case PINK -> Blocks.PINK_WOOL;
            case GRAY -> Blocks.GRAY_WOOL;
            case LIGHT_GRAY -> Blocks.LIGHT_GRAY_WOOL;
            case CYAN -> Blocks.CYAN_WOOL;
            case PURPLE -> Blocks.PURPLE_WOOL;
            case BLUE -> Blocks.BLUE_WOOL;
            case BROWN -> Blocks.BROWN_WOOL;
            case GREEN -> Blocks.GREEN_WOOL;
            case RED -> Blocks.RED_WOOL;
            case BLACK -> Blocks.BLACK_WOOL;
        };
    }

    /** Plan §1 "the bed is not on the re-entry cooldown". */
    public static boolean isReentryOnCooldown(Level level, BlockPos halfPos) {
        Long lastRelease = REENTRY_COOLDOWN_TIMES.get(cooldownKey(level, halfPos));
        return lastRelease != null && level.getGameTime() - lastRelease < REENTRY_COOLDOWN_TICKS;
    }

    /** Stamps both halves — "keyed on both halves" per plan — so a roach released from either half
     *  can't immediately re-enter through the other one either. A half whose bed state has already
     *  been destroyed by the time this runs (the pending-removal path) simply has nothing to stamp
     *  a partner for; there is no bed left there to re-enter anyway. */
    private static void stampReentryCooldownBothHalves(Level level, BlockPos halfPos) {
        markReleased(level, halfPos);
        BlockState state = level.getBlockState(halfPos);
        if (state.is(BlockTags.BEDS)) {
            markReleased(level, halfPos.relative(BedBlock.getConnectedDirection(state)));
        }
    }

    private static void markReleased(Level level, BlockPos pos) {
        long gameTime = level.getGameTime();
        REENTRY_COOLDOWN_TIMES.put(cooldownKey(level, pos), gameTime);
        if (REENTRY_COOLDOWN_TIMES.size() > REENTRY_COOLDOWN_CACHE_LIMIT) {
            REENTRY_COOLDOWN_TIMES.entrySet().removeIf(e -> e.getValue() + 200L < gameTime);
        }
    }

    private static String cooldownKey(Level level, BlockPos pos) {
        return level.dimension().location() + ":" + pos.asLong();
    }

    private static BedZone zoneOf(CompoundTag entry) {
        try {
            return BedZone.valueOf(entry.getString(ZONE_KEY));
        } catch (IllegalArgumentException malformedOrLegacyZone) {
            return BedZone.UNDER;
        }
    }

    private static ListTag getReserve(BlockEntity blockEntity) {
        return blockEntity.getPersistentData().getList(RESERVE_KEY, Tag.TAG_COMPOUND);
    }

    /** Plan §1 Store step 4: {@code setChanged()} (BlockEntity-internal dirty flag) + {@code
     *  level.blockEntityChanged} (marks the chunk unsaved so the change actually persists) — same
     *  pairing {@code CockroachContainerReserve#markChanged} uses. Unlike containers, bed reserve
     *  entries have no client-visible representation, so there is no {@code sendBlockUpdated} half
     *  to this — nothing here needs syncing to any client. */
    private static void markChanged(Level level, BlockPos pos, BlockEntity blockEntity) {
        blockEntity.setChanged();
        level.blockEntityChanged(pos);
    }
}
