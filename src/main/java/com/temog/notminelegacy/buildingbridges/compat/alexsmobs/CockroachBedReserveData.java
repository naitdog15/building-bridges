package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Feature 1 (bed hiding) — plan §1/§4.1. Per-{@link ServerLevel} {@link SavedData} that tracks
 * which bed-half positions currently hold a {@link CockroachBedReserve} entry list, so {@link
 * CockroachBedEventHandler}'s 20-tick dwell pass can visit exactly those positions instead of
 * scanning every loaded chunk. Registered by {@link CockroachBedReserve#store} and unregistered by
 * the dwell pass itself once a position has no bed/BlockEntity left or its entry list drains empty
 * (plan §1 "Dwell exit" / "Tracker") — mirrors {@link CockroachContainerReserveTracker}'s shape, but
 * persisted (a bed-hidden roach can sit dormant far longer than a container camper, so surviving a
 * restart matters here — containers' in-memory tracker instead relies on {@code
 * CockroachSpiderEventHandler}'s chunk-load rescan to rebuild itself).
 *
 * <p>Stored as a single {@link LongArrayTag} of {@link BlockPos#asLong()} values (plan §4.1) rather
 * than the {@code ListTag} of x/y/z compounds {@code StarwellTracker} uses — positions here are
 * write-once-per-store and read-in-bulk every 20 ticks, so the more compact packed form is a plain
 * win with no compatibility cost (nothing else reads this tag).
 */
public final class CockroachBedReserveData extends SavedData {

    private static final String DATA_NAME = "buildingbridges_cockroach_beds";
    private static final String POSITIONS_KEY = "Positions";

    /** Insertion-ordered so a debug dump / future log is stable; correctness never depends on order. */
    private final Set<BlockPos> positions = new LinkedHashSet<>();

    public CockroachBedReserveData() {
    }

    private CockroachBedReserveData(CompoundTag tag) {
        if (tag.contains(POSITIONS_KEY, Tag.TAG_LONG_ARRAY)) {
            for (long packed : tag.getLongArray(POSITIONS_KEY)) {
                positions.add(BlockPos.of(packed));
            }
        }
    }

    /** Retrieve (or create) the tracker for the given server level. */
    public static CockroachBedReserveData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                CockroachBedReserveData::new, // load
                CockroachBedReserveData::new, // create
                DATA_NAME);
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        long[] packed = new long[positions.size()];
        int i = 0;
        for (BlockPos pos : positions) {
            packed[i++] = pos.asLong();
        }
        tag.put(POSITIONS_KEY, new LongArrayTag(packed));
        return tag;
    }

    /** Called from {@link CockroachBedReserve#store} right after an entry is written. Idempotent. */
    public void register(BlockPos pos) {
        if (positions.add(pos.immutable())) {
            setDirty();
        }
    }

    /** Called from {@link CockroachBedEventHandler}'s dwell pass once a position has nothing left
     *  to track (no bed/BlockEntity there any more, or its entry list just drained empty). */
    public void unregister(BlockPos pos) {
        if (positions.remove(pos)) {
            setDirty();
        }
    }

    /** A defensive copy — the dwell pass may unregister positions while iterating its own snapshot,
     *  and iterating this set live while mutating it (via {@link #unregister}) would throw. Empty
     *  set is cheap (no allocation) so an idle world with no tracked beds costs nothing per tick. */
    public Set<BlockPos> positions() {
        return positions.isEmpty() ? Set.of() : new LinkedHashSet<>(positions);
    }
}
