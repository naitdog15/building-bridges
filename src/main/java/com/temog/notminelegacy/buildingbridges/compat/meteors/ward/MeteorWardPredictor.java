package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

/**
 * Straight-ray landing prediction for an Oh My Meteors meteor. OMM applies no gravity, so the direction never
 * changes: the landing point is the first block of descent where the ray is at or below the surface. Speed only
 * decides WHEN a meteor lands, never WHERE.
 *
 * <p>Pure numbers, no Minecraft types, so it can be checked without a game. The surface source answers
 * {@link #UNLOADED} for a column whose chunk is not loaded; the walk then stops and the answer is "unknown"
 * (null), because the predictor must never load or generate a chunk.
 */
public final class MeteorWardPredictor {
    /** Surface answer for a column that is not loaded. */
    public static final int UNLOADED = Integer.MIN_VALUE;
    /** Oh My Meteors discards a meteor above this height. */
    public static final double MAX_Y = 2000.0D;
    private static final int MAX_STEPS = 2600;

    private MeteorWardPredictor() {}

    /** Height source: the y of the first air block above the surface at a column, or UNLOADED. */
    @FunctionalInterface
    public interface Surface {
        int at(int x, int z);
    }

    /**
     * @return {x, surfaceY, z} of the predicted landing, or null when the meteor does not come down (vy >= 0), is out
     *         of range, falls out of the world, or crosses a column that is not loaded before landing.
     */
    public static int[] predict(double x, double y, double z, double vx, double vy, double vz, int minY, Surface surface) {
        if (!(vy < -1.0E-6D) || y > MAX_Y || Double.isNaN(x + y + z + vx + vy + vz)) {
            return null;
        }
        double kx = vx / -vy;
        double kz = vz / -vy;
        int steps = (int) Math.min(MAX_STEPS, Math.ceil(y - minY) + 1);
        for (int i = 0; i <= steps; i++) {
            double cy = y - i;
            int bx = (int) Math.floor(x + kx * i);
            int bz = (int) Math.floor(z + kz * i);
            int s = surface.at(bx, bz);
            if (s == UNLOADED) {
                return null;
            }
            if (cy <= s) {
                return new int[] {bx, s, bz};
            }
            if (cy < minY) {
                return null;
            }
        }
        return null;
    }
}
