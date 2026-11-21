package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

/**
 * Pure column choice for a tribute chest whose landing column is a fluid surface (water or lava). No Minecraft
 * types, so it can be checked without a game. The caller supplies what each column is; this class only decides
 * where the tribute goes. One bounded pass, no retries: every outcome finishes the job.
 *
 * <p>Ice counts as solid (the caller reports it as {@link Surface#SOLID}). Unloaded columns are never used.
 */
public final class MeteorWardColumns {
    /** Search radius (blocks, circular) for a shore column when the landing surface is water. */
    public static final int WATER_RADIUS = 16;
    /** Search radius when the landing surface is lava (items would burn, so it looks further). */
    public static final int LAVA_RADIUS = 32;

    private MeteorWardColumns() {}

    /** What a column is, as far as a chest is concerned. */
    public enum Surface {
        /** A chest can stand here (open sky above a solid, fluid-free cell, ice included). */
        SOLID,
        WATER,
        LAVA,
        /** Dry but unusable (covered, no sturdy floor). */
        OTHER,
        /** Chunk not loaded: never used, never loaded. */
        UNLOADED
    }

    public enum Kind {
        /** Not a fluid landing: the caller keeps its normal behaviour. */
        NORMAL,
        /** Chest in the shore column (x, z of the result). */
        SHORE_CHEST,
        /** No shore in range over water: drop the items at the landing surface (they float). */
        DROP_ON_WATER,
        /** No shore in range over lava: expire the job (log once). */
        EXPIRE
    }

    @FunctionalInterface
    public interface Probe {
        Surface at(int x, int z);
    }

    public record Result(Kind kind, int x, int z) {}

    public static int radiusFor(Surface landing) {
        return landing == Surface.LAVA ? LAVA_RADIUS : WATER_RADIUS;
    }

    /** The nearest (Euclidean, then smaller dx, then smaller dz) SOLID column within a circle of {@code radius}; null if none. */
    public static int[] nearestSolid(Probe probe, int x, int z, int radius) {
        int bestD = Integer.MAX_VALUE;
        int[] best = null;
        long r2 = (long) radius * radius;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                int d = dx * dx + dz * dz;
                if (d == 0 || d > r2 || d > bestD) {
                    continue;
                }
                if (d == bestD && best != null && (dx > best[0] - x || (dx == best[0] - x && dz >= best[1] - z))) {
                    continue;
                }
                if (probe.at(x + dx, z + dz) == Surface.SOLID) {
                    bestD = d;
                    best = new int[] {x + dx, z + dz};
                }
            }
        }
        return best;
    }

    /** Decides the outcome for a landing column of the given surface type. */
    public static Result decide(Surface landing, Probe probe, int x, int z) {
        if (landing != Surface.WATER && landing != Surface.LAVA) {
            return new Result(Kind.NORMAL, x, z);
        }
        int[] shore = nearestSolid(probe, x, z, radiusFor(landing));
        if (shore != null) {
            return new Result(Kind.SHORE_CHEST, shore[0], shore[1]);
        }
        return new Result(landing == Surface.WATER ? Kind.DROP_ON_WATER : Kind.EXPIRE, x, z);
    }
}
