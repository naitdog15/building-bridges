package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Feature 1 (bed hiding) — plan §1/§4.1. Caller-facing orchestrator: the gap mixin's RETURN tick
 * (touched entry, H3b), the shelter-seeking hooks (deliberate entry + scoring, H5a-g), the sleep
 * mixin ({@link CockroachBedSleepEjectMixin}) and the removal mixin ({@link
 * CockroachBedRemovalMixin}) all call in here rather than into {@link CockroachBedReserve}
 * directly. This class owns every cross-half concern (population summed over both halves, finding
 * the partner half, the scan/zone-choice/cadence/cooldown logic); {@link CockroachBedReserve} owns
 * the single-half NBT storage engine and every release path.
 */
public final class CockroachBedHide {

    /** Non-emergency touched entries are throttled to roughly once every 4 ticks per roach, the
     *  same cadence idiom {@code CockroachContainerReserve}'s callers use elsewhere in the gap
     *  mixin — staggered per-entity via {@code (tickCount + id) % N} so not every roach rolls on
     *  the same tick. */
    private static final int TOUCHED_ENTRY_CADENCE_TICKS = 4;

    /** Roach AABB inflation for the touched-entry bed scan (plan §1 "Entering"). */
    private static final double TOUCH_SCAN_INFLATE_X = 0.25D;
    private static final double TOUCH_SCAN_INFLATE_Y = 0.10D;
    private static final double TOUCH_SCAN_INFLATE_Z = 0.25D;

    /** Deliberate-entry proximity gate (plan §1 "Deliberate entry"): horizontal distance to the
     *  half's AABB and vertical distance to its floor. */
    private static final double DELIBERATE_ENTRY_HORIZONTAL_RANGE = 0.6D;
    private static final double DELIBERATE_ENTRY_VERTICAL_RANGE = 1.0D;

    /** "Standing on the mattress" zone-choice threshold (plan §1 "Zone choice"): feet at or above
     *  the half's own Y plus this offset. */
    private static final double MATTRESS_STANDING_Y_OFFSET = 0.5D;

    private CockroachBedHide() {
    }

    /** Whether {@code pos} is a bed half BB may reserve a roach into — tags/BlockEntity/population/
     *  cooldown/a usable floor-level neighbour cell, per plan §4.1. This is also the filter the
     *  light-/emergency-shelter scoring (H5a-g, INTEGRATION) uses to decide a bed candidate is
     *  worth pathing toward at all, and {@link #tryEnterBed} (deliberate entry) inherits the
     *  cooldown check through this call rather than re-checking it itself.
     *
     *  <p>The cooldown check used to live only in {@link #tryEnterTouchedBed}'s own scan loop, on
     *  the theory that deliberate entry (H5g, once a shelter pursuit already picked a bed target
     *  via {@code isHideableBed}) never needed it. That let a sleep- or destroy-ejected roach —
     *  released with {@code setLastHurtByMob(sleeper)}, which keeps
     *  {@code CockroachGapNavigation#isEmergencyContainerShelter} true for ~100 ticks — walk right
     *  back into the SAME bed the very next RETURN tick: the shelter search would happily re-pick
     *  it (nothing else is closer than the bed the roach is standing next to) and
     *  {@code tryEnterBed} had no cooldown gate of its own to stop it. Checking it here closes
     *  that hole for every caller at once. */
    public static boolean isHideableBed(Level level, BlockPos pos) {
        if (!CockroachConfig.BED_HIDING_ENABLED.get()) {
            return false;
        }
        if (!level.getBlockState(pos).is(BlockTags.BEDS)) {
            return false;
        }
        if (level.getBlockEntity(pos) == null) {
            return false;
        }
        if (countBedCockroaches(level, pos) >= CockroachConfig.BED_MAX_POPULATION.get()) {
            return false;
        }
        if (CockroachBedReserve.isReentryOnCooldown(level, pos)) {
            return false;
        }
        return CockroachBedReserve.findFloorNeighborCell(level, pos, Vec3.atCenterOf(pos)) != null;
    }

    /**
     * Non-deliberate entry from the gap mixin's RETURN tick (H3b), right after the touched-container
     * attempt already failed for this roach this tick. Plan §1 "Entering":
     * <ol>
     *   <li>master switch, server side, not in love unless this is an emergency;</li>
     *   <li>not already burrowing or container-camping — mirrors {@code
     *       tryEnterTouchedContainerCamp}'s own top guard one call up the same chain, so a roach
     *       mid-squeeze or already camping in a container never also gets swept into a bed;</li>
     *   <li>non-emergency entrants are cadence- and chance-gated;</li>
     *   <li>scan the roach's own (inflated) AABB for a hideable bed half ({@link #isHideableBed}
     *       itself checks the re-entry cooldown).</li>
     * </ol>
     */
    public static boolean tryEnterTouchedBed(Mob roach, boolean emergency) {
        if (!CockroachConfig.BED_HIDING_ENABLED.get()) {
            return false;
        }
        if (!(roach.level() instanceof ServerLevel level)) {
            return false;
        }
        boolean inLove = roach instanceof Animal animal && animal.isInLove();
        if (!emergency && inLove) {
            return false;
        }
        if (roach instanceof CockroachBurrowState burrowing && burrowing.buildingbridges$isBurrowing()) {
            return false;
        }
        if (!emergency) {
            if ((roach.tickCount + roach.getId()) % TOUCHED_ENTRY_CADENCE_TICKS != 0) {
                return false;
            }
            if (level.random.nextDouble() >= CockroachConfig.BED_ENTRY_CHANCE.get()) {
                return false;
            }
        }

        AABB bounds = roach.getBoundingBox().inflate(TOUCH_SCAN_INFLATE_X, TOUCH_SCAN_INFLATE_Y, TOUCH_SCAN_INFLATE_Z);
        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ);
        for (BlockPos check : BlockPos.betweenClosed(min, max)) {
            BlockPos candidate = check.immutable();
            if (!isHideableBed(level, candidate)) {
                continue;
            }
            CockroachBedReserve.BedZone zone = chooseZone(level, roach, candidate, emergency);
            if (CockroachBedReserve.store(level, candidate, roach, zone)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Deliberate entry once a light-/emergency-shelter pursuit reaches a bed target (H5g,
     * INTEGRATION). No chance roll, no cadence gate; the caller already validated {@code bedPos} via
     * {@link #isHideableBed} when it picked this target, so this only re-checks the close-range
     * arrival condition (plan §1 "Deliberate entry") before storing.
     */
    public static boolean tryEnterBed(Mob roach, BlockPos bedPos, boolean emergency) {
        if (!CockroachConfig.BED_HIDING_ENABLED.get()) {
            return false;
        }
        if (!(roach.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!isHideableBed(level, bedPos)) {
            return false;
        }
        if (horizontalDistanceToBlock(roach.getX(), roach.getZ(), bedPos) > DELIBERATE_ENTRY_HORIZONTAL_RANGE) {
            return false;
        }
        if (Math.abs(roach.getY() - bedPos.getY()) > DELIBERATE_ENTRY_VERTICAL_RANGE) {
            return false;
        }
        CockroachBedReserve.BedZone zone = chooseZone(level, roach, bedPos, emergency);
        return CockroachBedReserve.store(level, bedPos, roach, zone);
    }

    /** Horizontal distance from {@code (x, z)} to the block's 1x1 footprint (not just its centre —
     *  plan §1 "horizontal distance to the half's AABB"). */
    private static double horizontalDistanceToBlock(double x, double z, BlockPos pos) {
        double dx = Math.max(0.0D, Math.max(pos.getX() - x, x - (pos.getX() + 1.0D)));
        double dz = Math.max(0.0D, Math.max(pos.getZ() - z, z - (pos.getZ() + 1.0D)));
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Plan §1 "Zone choice", in the plan's own priority order. */
    private static CockroachBedReserve.BedZone chooseZone(ServerLevel level, Mob roach, BlockPos halfPos, boolean emergency) {
        if (roach.getY() >= halfPos.getY() + MATTRESS_STANDING_Y_OFFSET) {
            return CockroachBedReserve.BedZone.IN;
        }
        if (emergency) {
            return CockroachBedReserve.BedZone.UNDER;
        }
        BlockState state = level.getBlockState(halfPos);
        if (state.hasProperty(BedBlock.OCCUPIED) && state.getValue(BedBlock.OCCUPIED)) {
            return CockroachBedReserve.BedZone.UNDER;
        }
        return level.random.nextDouble() < CockroachConfig.BED_IN_HIDE_CHANCE.get()
                ? CockroachBedReserve.BedZone.IN
                : CockroachBedReserve.BedZone.UNDER;
    }

    /** Beds are not pathfindable ({@code BedBlock#isPathfindable} is always {@code false}) — every
     *  {@code createPath} on a shelter target routes its bed candidates through this first (plan §1
     *  H5f). Non-bed targets pass through unchanged, same as a genuinely non-bed target already
     *  does. */
    public static BlockPos pathTargetFor(Level level, BlockPos target, Vec3 from) {
        if (!level.getBlockState(target).is(BlockTags.BEDS)) {
            return target;
        }
        BlockPos cell = CockroachBedReserve.findFloorNeighborCell(level, target, from);
        return cell != null ? cell : target;
    }

    /** Cockroaches currently reserved in either half of the bed at {@code pos} — the population cap
     *  is checked against both halves combined (plan §1 "Entering"). */
    public static int countBedCockroaches(Level level, BlockPos pos) {
        int total = CockroachBedReserve.count(level, pos);
        BlockState state = level.getBlockState(pos);
        if (state.is(BlockTags.BEDS) && state.hasProperty(BedBlock.FACING)) {
            BlockPos partner = pos.relative(BedBlock.getConnectedDirection(state));
            if (!partner.equals(pos)) {
                total += CockroachBedReserve.count(level, partner);
            }
        }
        return total;
    }

    /**
     * {@code LivingEntity.startSleeping} TAIL hook (via {@link CockroachBedSleepEjectMixin}) — any
     * sleeper, not just players (plan §1 "Sleep eject" is ratified for "any sleeping LivingEntity").
     * Releases both halves independently; each half rolls its own entries' chances via {@link
     * CockroachBedReserve#releaseForSleep}.
     */
    public static void onSleepStart(ServerLevel level, BlockPos sleepPos, LivingEntity sleeper) {
        if (!CockroachConfig.BED_HIDING_ENABLED.get()) {
            return;
        }
        BlockState state = level.getBlockState(sleepPos);
        if (!state.is(BlockTags.BEDS)) {
            return;
        }
        CockroachBedReserve.releaseForSleep(level, sleepPos, sleeper);
        if (state.hasProperty(BedBlock.FACING)) {
            BlockPos partner = sleepPos.relative(BedBlock.getConnectedDirection(state));
            if (!partner.equals(sleepPos)) {
                CockroachBedReserve.releaseForSleep(level, partner, sleeper);
            }
        }
    }

    /**
     * {@code BlockBehaviour.onRemove} HEAD hook (via {@link CockroachBedRemovalMixin}) — queues a
     * frantic release of {@code pos}'s own entries for the very next server tick (plan §1 "Destroy
     * eject"). Only handles the specific half being removed: breaking one half also updates/removes
     * the partner half separately (vanilla {@code BedBlock#updateShape}), which fires this same hook
     * again for that half in its own right.
     */
    public static void onBedRemoved(ServerLevel level, BlockPos pos, BlockState state) {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return;
        }
        ListTag reserve = CockroachBedReserve.copyReserve(blockEntity);
        if (!reserve.isEmpty()) {
            CockroachBedReserve.queuePendingRelease(level, pos, reserve);
        }
    }
}
