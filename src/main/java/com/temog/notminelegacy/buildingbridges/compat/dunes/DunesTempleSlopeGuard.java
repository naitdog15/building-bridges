package com.temog.notminelegacy.buildingbridges.compat.dunes;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;

import org.slf4j.Logger;

/**
 * Rejects Temple of Duality starts whose entrance stands on a different terrain height than the start
 * origin (chunk centre): the door would be buried or exposed (TOD-VARIANTS.md section 3).
 *
 * <p>Runs on the finished {@link StructureStart}: finds the {@code temple_of_duality/entrance} piece
 * (rotation already in its bounding box) and compares {@code DunesTerrainQuery#surfaceAt} at its centre
 * against the origin. Reflective, no compile dependency. Only armed with the dnl pack; fails open.
 */
public final class DunesTempleSlopeGuard {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String QUERY_CLASS = "com.temog.thedunes.worldgen.DunesTerrainQuery";
    private static final String ENTRANCE_MARK = "temple_of_duality/entrance]";
    /** Largest allowed |surface(entrance) - surface(origin)| in blocks. */
    public static final int SLOPE_MAX = 4;

    private static volatile boolean broken;
    private static Method forContext;
    private static Method surfaceAt;
    private static final Map<ChunkGenerator, Optional<Object>> QUERIES = new WeakHashMap<>();
    private static final ThreadLocal<Long> SEED = new ThreadLocal<>();

    private DunesTempleSlopeGuard() {}

    public static void setSeed(long seed) { SEED.set(seed); }

    /** True when the start must be discarded. */
    public static boolean rejects(ChunkGenerator generator, StructureStart start) {
        if (broken || !DunesTempleSpaceGuard.isArmed()) return false;
        Long seed = SEED.get();
        if (seed == null) return false;
        try {
            BlockPos entrance = null;
            for (StructurePiece piece : start.getPieces()) {
                if (piece instanceof PoolElementStructurePiece p && p.getElement().toString().contains(ENTRANCE_MARK)) {
                    entrance = piece.getBoundingBox().getCenter();
                    break;
                }
            }
            if (entrance == null) return false;
            Object query = query(generator, seed);
            if (query == null) return false;
            int ox = start.getChunkPos().getMiddleBlockX();
            int oz = start.getChunkPos().getMiddleBlockZ();
            double a = (double) surfaceAt.invoke(query, entrance.getX(), entrance.getZ());
            double b = (double) surfaceAt.invoke(query, ox, oz);
            return Math.abs(a - b) > SLOPE_MAX;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            LOGGER.warn("[BuildingBridges] Dunes temple slope guard disabled (Dunes API mismatch): {}", e.toString());
            return false;
        }
    }

    private static Object query(ChunkGenerator generator, long seed) throws ReflectiveOperationException {
        resolve();
        synchronized (QUERIES) {
            Optional<Object> cached = QUERIES.get(generator);
            if (cached == null) {
                Optional<?> q = (Optional<?>) forContext.invoke(null, seed, generator);
                cached = q.map(o -> (Object) o);
                if (cached.isPresent()) QUERIES.put(generator, cached); // retry later when empty
            }
            return cached.orElse(null);
        }
    }

    private static synchronized void resolve() throws ReflectiveOperationException {
        if (surfaceAt != null) return;
        Class<?> queryClass = Class.forName(QUERY_CLASS);
        forContext = queryClass.getMethod("forContext", long.class, ChunkGenerator.class);
        surfaceAt = queryClass.getMethod("surfaceAt", int.class, int.class);
    }
}
