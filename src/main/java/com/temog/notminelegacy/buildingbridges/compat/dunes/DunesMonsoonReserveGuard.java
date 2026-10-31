package com.temog.notminelegacy.buildingbridges.compat.dunes;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import com.mojang.logging.LogUtils;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import org.slf4j.Logger;

/**
 * Keeps foreign (non-{@code thedunes}) structure starts out of the Monsoon Grand Temple reserve.
 *
 * <p>Reads the reserve from The Dunes at runtime, reflectively (no compile dependency):
 * {@code DunesTerrainQuery.forContext(seed, generator)} then {@code monsoonReserves(x, z)}, which
 * returns axis-aligned squares ({@code minX <= x < maxX}). Sizes change between Dunes waves, so they
 * are never hard-coded here. Contract: {@code _reference/the-dunes/.../w2/headroom/MONSOON-RESERVE.md}.
 *
 * <p>Rules (contract section 4): skip when the start's possible footprint (start chunk centre +/-
 * {@link #START_REACH}) intersects the reserve grown by {@link #MARGIN}; also skip when it comes within
 * {@link #LUSH_MARGIN} of the reserve and {@code monsoonLushAt} is positive at the start (water/bench risk). Fails open: any reflection error, an empty
 * query (non-Dunes generator) or no reserve means the start is allowed.
 */
public final class DunesMonsoonReserveGuard {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String QUERY_CLASS = "com.temog.thedunes.worldgen.DunesTerrainQuery";
    private static final String DUNES_NAMESPACE = "thedunes";
    /** The reserves (monsoon slots) exist for this structure: exempt it from the keep-out (bb-contract README). */
    private static final net.minecraft.resources.ResourceLocation SLOT_HOSTED =
            new net.minecraft.resources.ResourceLocation("call_of_yucutan", "overgrown_temple");
    /** Margin around the reserve square (contract: at least 32 now, 40 after Dunes Wave 2b). */
    public static final int MARGIN = 40;
    /** Wider margin applied only where the bowl floor is lush (pools, channels, benches). */
    public static final int LUSH_MARGIN = 64;
    /** Foreign start reach: CoY max_distance_from_center is 64 blocks. */
    public static final int START_REACH = 64;

    private static volatile boolean armed;
    private static volatile boolean broken;
    private static Method forContext;
    private static Method monsoonReserves;
    private static Method monsoonLushAt;
    private static Method minX, minZ, maxX, maxZ;
    private static final Map<ChunkGenerator, Optional<Object>> QUERIES = new WeakHashMap<>();

    private DunesMonsoonReserveGuard() {}

    static void arm() { armed = true; }

    public static boolean shouldBlock(ChunkGenerator generator, long seed, StructureSet.StructureSelectionEntry entry,
                                      ChunkPos pos) {
        if (!armed || broken) return false;
        if (entry.structure().unwrapKey().map(k -> DUNES_NAMESPACE.equals(k.location().getNamespace())
                || SLOT_HOSTED.equals(k.location())).orElse(true)) {
            return false;
        }
        try {
            Object query = query(generator, seed);
            if (query == null) return false;
            int cx = pos.getMiddleBlockX();
            int cz = pos.getMiddleBlockZ();
            List<?> reserves = (List<?>) monsoonReserves.invoke(query, (double) cx, (double) cz);
            Boolean lush = null;
            for (Object r : reserves) {
                if (meets(r, cx, cz, MARGIN)) return true;
                if (meets(r, cx, cz, LUSH_MARGIN)) {
                    if (lush == null) lush = (double) monsoonLushAt.invoke(query, cx, cz) > 0.0;
                    if (lush) return true;
                }
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            LOGGER.warn("[BuildingBridges] Dunes Monsoon reserve guard disabled (Dunes API mismatch): {}", e.toString());
            return false;
        }
    }

    private static boolean meets(Object reserve, int cx, int cz, int margin) throws ReflectiveOperationException {
        int x0 = (int) minX.invoke(reserve) - margin;
        int z0 = (int) minZ.invoke(reserve) - margin;
        int x1 = (int) maxX.invoke(reserve) + margin;
        int z1 = (int) maxZ.invoke(reserve) + margin;
        return cx + START_REACH >= x0 && cx - START_REACH < x1
                && cz + START_REACH >= z0 && cz - START_REACH < z1;
    }

    private static Object query(ChunkGenerator generator, long seed) throws ReflectiveOperationException {
        resolve();
        synchronized (QUERIES) {
            Optional<Object> cached = QUERIES.get(generator);
            if (cached == null) {
                Optional<?> q = (Optional<?>) forContext.invoke(null, seed, generator);
                cached = q.map(o -> (Object) o);
                QUERIES.put(generator, cached);
            }
            return cached.orElse(null);
        }
    }

    private static synchronized void resolve() throws ReflectiveOperationException {
        if (monsoonReserves != null) return;
        Class<?> queryClass = Class.forName(QUERY_CLASS);
        forContext = queryClass.getMethod("forContext", long.class, ChunkGenerator.class);
        Method reserves = queryClass.getMethod("monsoonReserves", double.class, double.class);
        monsoonLushAt = queryClass.getMethod("monsoonLushAt", int.class, int.class);
        Class<?> envelope = Class.forName("com.temog.thedunes.worldgen.field.NecropolisMath$ReserveEnvelope");
        minX = envelope.getMethod("minX");
        minZ = envelope.getMethod("minZ");
        maxX = envelope.getMethod("maxX");
        maxZ = envelope.getMethod("maxZ");
        monsoonReserves = reserves;
    }
}
