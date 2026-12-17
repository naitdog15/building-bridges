package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * Bounded cache of per-source scan results (the weave's source fields: Meteoric absorption, Cindrite heat, Rimerite
 * frost), shared by every receiver of a source. Key is dimension plus block, an entry lives {@value #TTL} ticks, at
 * most {@value #MAX} entries per dimension (least recently used goes first). A block change within {@value #REACH}
 * blocks of a cached source, a chunk unload, a level unload and a server stop drop the entries they could have
 * staled. Server thread only.
 */
public final class SourceFieldCache {
    public static final int TTL = 40;
    /** How long past its end an expired (not invalidated) entry may still be served while its rescan waits. */
    public static final int STALE_FOR = 120;
    public static final int MAX = 512;
    /** Largest Chebyshev reach of a source scan. */
    public static final int REACH = 3;

    /** The cached numbers of one source and the game time they stop being valid. */
    public record Entry(long expires, double[] values) {}

    private static final class Dim {
        final LinkedHashMap<Long, Entry> lru = new LinkedHashMap<>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Entry> eldest) {
                if (size() > MAX) {
                    forgetChunk(eldest.getKey());
                    return true;
                }
                return false;
            }
        };
        final Map<Long, Set<Long>> byChunk = new HashMap<>();

        void forgetChunk(long pos) {
            long chunk = chunkOf(pos);
            Set<Long> set = byChunk.get(chunk);
            if (set != null) {
                set.remove(pos);
                if (set.isEmpty()) {
                    byChunk.remove(chunk);
                }
            }
        }
    }

    private static final Map<ResourceKey<Level>, Dim> DIMS = new HashMap<>();
    private static int hits;
    private static int misses;

    private SourceFieldCache() {}

    private static long chunkOf(long pos) {
        BlockPos p = BlockPos.of(pos);
        return ChunkPos.asLong(SectionPos.blockToSectionCoord(p.getX()), SectionPos.blockToSectionCoord(p.getZ()));
    }

    /** The live entry for a source, or null (absent or expired). */
    public static Entry get(Level level, BlockPos pos) {
        Dim dim = DIMS.get(level.dimension());
        if (dim == null) {
            misses++;
            return null;
        }
        Entry entry = dim.lru.get(pos.asLong());
        if (entry == null || entry.expires() <= level.getGameTime()) {
            // An expired entry stays (until STALE_FOR past its end) so a source the budget cannot rescan yet keeps its
            // last field instead of going dark; only block changes and unloads drop an entry outright.
            if (entry != null && entry.expires() + STALE_FOR <= level.getGameTime()) {
                dim.lru.remove(pos.asLong());
                dim.forgetChunk(pos.asLong());
            }
            misses++;
            return null;
        }
        hits++;
        return entry;
    }

    /**
     * The last field of a source whose entry has expired but was not invalidated (no block change near it), at most
     * {@value #STALE_FOR} ticks past its end; null otherwise. Used only while its rescan waits for budget.
     */
    public static double[] stale(Level level, BlockPos pos) {
        Dim dim = DIMS.get(level.dimension());
        Entry entry = dim == null ? null : dim.lru.get(pos.asLong());
        return entry != null && entry.expires() + STALE_FOR > level.getGameTime() ? entry.values() : null;
    }

    public static void put(Level level, BlockPos pos, double... values) {
        Dim dim = DIMS.computeIfAbsent(level.dimension(), k -> new Dim());
        long key = pos.asLong();
        // Spread the expiries (0..19 ticks by position) so sources placed together do not all rescan in the same tick.
        int jitter = (int) Math.floorMod(key * 0x9E3779B97F4A7C15L >>> 40, 20L);
        dim.lru.put(key, new Entry(level.getGameTime() + TTL + jitter, values));
        dim.byChunk.computeIfAbsent(chunkOf(key), k -> new HashSet<>()).add(key);
    }

    /** A block changed at {@code changed}: drops every cached source within reach of it. */
    public static void invalidateAround(Level level, BlockPos changed) {
        Dim dim = DIMS.get(level.dimension());
        if (dim == null || dim.lru.isEmpty()) {
            return;
        }
        int cx0 = SectionPos.blockToSectionCoord(changed.getX() - REACH);
        int cx1 = SectionPos.blockToSectionCoord(changed.getX() + REACH);
        int cz0 = SectionPos.blockToSectionCoord(changed.getZ() - REACH);
        int cz1 = SectionPos.blockToSectionCoord(changed.getZ() + REACH);
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                Set<Long> set = dim.byChunk.get(ChunkPos.asLong(cx, cz));
                if (set == null) {
                    continue;
                }
                for (Iterator<Long> it = set.iterator(); it.hasNext();) {
                    long key = it.next();
                    BlockPos source = BlockPos.of(key);
                    if (Math.abs(source.getX() - changed.getX()) <= REACH && Math.abs(source.getY() - changed.getY()) <= REACH
                            && Math.abs(source.getZ() - changed.getZ()) <= REACH) {
                        dim.lru.remove(key);
                        it.remove();
                    }
                }
                if (set.isEmpty()) {
                    dim.byChunk.remove(ChunkPos.asLong(cx, cz));
                }
            }
        }
    }

    /** A chunk unloaded: drops the sources in it and the ones whose scan reaches into it. */
    public static void invalidateChunk(Level level, ChunkPos chunk) {
        Dim dim = DIMS.get(level.dimension());
        if (dim == null) {
            return;
        }
        for (int cx = chunk.x - 1; cx <= chunk.x + 1; cx++) {
            for (int cz = chunk.z - 1; cz <= chunk.z + 1; cz++) {
                Set<Long> set = dim.byChunk.remove(ChunkPos.asLong(cx, cz));
                if (set != null) {
                    for (long key : set) {
                        dim.lru.remove(key);
                    }
                }
            }
        }
    }

    public static void clearLevel(Level level) {
        DIMS.remove(level.dimension());
    }

    public static void clearAll() {
        DIMS.clear();
    }

    public static int size(Level level) {
        Dim dim = DIMS.get(level.dimension());
        return dim == null ? 0 : dim.lru.size();
    }

    public static int hits() {
        return hits;
    }

    public static int misses() {
        return misses;
    }
}
