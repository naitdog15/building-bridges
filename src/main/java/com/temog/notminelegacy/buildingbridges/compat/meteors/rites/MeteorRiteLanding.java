package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsOmmReflection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.function.Predicate;

/**
 * Where a rite meteor may land. One set of rules for the Remnant Stars column check, the spawn-time divert and the
 * impact-time divert:
 * <ul>
 *   <li>sky_stone: the full read-only site viability (MeteorsAe2SitePlacer.viability) at the tuned size;</li>
 *   <li>plain and the Oh No, More Meteors! variants: solid ground, no fluid on it;</li>
 *   <li>always: region protection allows meteors at the column top.</li>
 * </ul>
 * The ring sweep mirrors Remnant Stars' StarLandingPlacer: random tries first, then a fixed sweep of 16 angles at the
 * inner, middle and outer radius, so a column the commit probe accepted is always found again. Never loads a chunk:
 * a column is tested for entity-ticking before its heightmap is read. No logging in here.
 */
public final class MeteorRiteLanding {
    private static final int RANDOM_TRIES = 12;
    private static final int PROBE_ANGLES = 16;
    /** Fallback of WP-B1's ae2VariantSizeMult while that key does not exist yet. */
    private static final double DEFAULT_SKY_STONE_SIZE_MULT = 1.15;
    /** Ring used when the payout did not say where the Starwell is: around the star itself. */
    public static final int FALLBACK_RING_MIN = 0;
    public static final int FALLBACK_RING_MAX = 16;

    private static boolean sizeMultResolved;
    @Nullable private static Method sizeMultMethod;

    private MeteorRiteLanding() {}

    /**
     * The size the sky stone meteor will have after BB's join tuning: base x ae2VariantSizeMult, rounded UP so the
     * column check is never more lenient than the real site, clamped to OMM's 1..50.
     */
    public static int tunedSize(String variant) {
        int base = MeteorsCompatConfig.meteorRitesSize();
        if (!MeteorRiteSpawner.SKY_STONE.equals(variant)) return base;
        return Math.max(1, Math.min(50, (int) Math.ceil(base * skyStoneSizeMult() - 1.0e-9)));
    }

    /** Reads MeteorsCompatConfig.ae2VariantSizeMult() by cached reflection (owned by another work package). */
    private static double skyStoneSizeMult() {
        if (!sizeMultResolved) {
            sizeMultResolved = true;
            try {
                sizeMultMethod = MeteorsCompatConfig.class.getMethod("ae2VariantSizeMult");
            } catch (Throwable t) {
                sizeMultMethod = null;
            }
        }
        Method m = sizeMultMethod;
        if (m == null) return DEFAULT_SKY_STONE_SIZE_MULT;
        try {
            Object v = m.invoke(null);
            if (v instanceof Number n && Double.isFinite(n.doubleValue()) && n.doubleValue() > 0.0) return n.doubleValue();
        } catch (Throwable ignored) {
            // fall through to the default
        }
        return DEFAULT_SKY_STONE_SIZE_MULT;
    }

    /**
     * True when the variant's meteor may land on this column top (region included). Reads only; the caller has made
     * sure the column's chunk is loaded or the checks below answer false without loading it.
     */
    public static boolean columnOk(ServerLevel level, BlockPos top, String variant, int tunedSize) {
        if (!MeteorsOmmReflection.regionAllows(level, top)) return false;
        if (MeteorRiteSpawner.SKY_STONE.equals(variant)) {
            return MeteorsAe2SitePlacer.viability(level, top, tunedSize) == null;
        }
        return MeteorsAe2SitePlacer.groundViable(level, top);
    }

    /**
     * Picks a ticking column in the ring around centre that passes columnOk and the extra test, or null when none
     * does right now. Returns the column top (MOTION_BLOCKING heightmap position).
     */
    @Nullable
    public static BlockPos pick(ServerLevel level, BlockPos centre, int ringMin, int ringMax, String variant,
                                int tunedSize, RandomSource random, @Nullable Predicate<BlockPos> extra) {
        int min = Math.max(0, ringMin);
        int max = Math.max(min, ringMax);
        for (int i = 0; i < RANDOM_TRIES; i++) {
            BlockPos col = ringColumn(centre, random.nextDouble() * Math.PI * 2.0, min + random.nextInt(max - min + 1), min, max);
            BlockPos top = test(level, col, variant, tunedSize, extra);
            if (top != null) return top;
        }
        int[] radii = {min, (min + max) / 2, max};
        for (int r : radii) {
            for (int a = 0; a < PROBE_ANGLES; a++) {
                BlockPos col = ringColumn(centre, a * (Math.PI * 2.0 / PROBE_ANGLES), r, min, max);
                BlockPos top = test(level, col, variant, tunedSize, extra);
                if (top != null) return top;
            }
        }
        return null;
    }

    /** The column top when the column is entity-ticking and acceptable, else null. Never loads a chunk. */
    @Nullable
    public static BlockPos test(ServerLevel level, @Nullable BlockPos col, String variant, int tunedSize,
                                @Nullable Predicate<BlockPos> extra) {
        if (col == null || !level.isPositionEntityTicking(col)) return null;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, col);
        if (!columnOk(level, top, variant, tunedSize)) return null;
        if (extra != null && !extra.test(top)) return null;
        return top;
    }

    /** The rounded ring column, or null when rounding put it outside [min, max] blocks (horizontal). */
    @Nullable
    private static BlockPos ringColumn(BlockPos centre, double angle, int radius, int min, int max) {
        int dx = (int) Math.round(radius * Math.cos(angle));
        int dz = (int) Math.round(radius * Math.sin(angle));
        long d2 = (long) dx * dx + (long) dz * dz;
        if (d2 < (long) min * min || d2 > (long) max * max) return null;
        return centre.offset(dx, 0, dz);
    }
}
