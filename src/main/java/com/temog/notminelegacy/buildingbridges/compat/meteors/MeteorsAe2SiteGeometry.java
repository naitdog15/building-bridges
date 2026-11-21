package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.BlockPos;

import java.util.HashSet;
import java.util.Set;

/**
 * Pure geometry of the Sky Stone meteor site (redesign 2026-11-21, PLAN-BB.md WP-B1). It decides which layer every cell
 * around the cube centre C belongs to. There is no world access: the answer is a function of (seed, OMM size, offset
 * from C) only, so the same seed always gives the same site and the placer, the viability checks and the tests can all
 * read the same numbers.
 *
 * Layers, inside to outside: room and floor (within 1 of C), calcite lining (the 98-cell shell, 2 from C), sky stone
 * seal (the 194-cell cover mask, 3 from C), sky stone root under C, then the sky stone body with a tuff under-crust and
 * a cobbled deepslate rind laid in patches. Spikes and certus bud accents sit on the crown.
 *
 * Coordinates are always offsets from C (dx, dy, dz). All tuning constants are in the one block below.
 */
final class MeteorsAe2SiteGeometry {

    // ------------------------------------------------------------------ tuning constants (one block)

    /** Half-width of the body: RH0 at size 2, RH0 + RH1 from size 12 up. */
    static final double RH0 = 3.0;
    static final double RH1 = 2.5;
    /** Height above C: RUP0 at size 2, RUP0 + RUP1 from size 12 up. Depth below C is the constant RDN. */
    static final double RUP0 = 2.6;
    static final double RUP1 = 1.2;
    static final double RDN = 2.6;
    /** A cell is in the body when its ellipsoid distance is at most 1 + NOISE * n, n per-cell hash noise in [-1, 1]. */
    static final double NOISE = 0.18;
    /** The site radius never drops below this (what radiusForSize returns; the depth rule reads it). */
    static final double MIN_SITE_RADIUS = 2.65;

    /** Cobbled deepslate rind: share of the skin per patch, from PCD0 at size 2 to PCD0 + PCD1 at size 12 and up. */
    static final double PCD0 = 0.22;
    static final double PCD1 = 0.13;
    /** Tuff under-crust: chance below a patch, from PT0 at size 2 to PT0 + PT1 at size 12 and up. */
    static final double PT0 = 0.60;
    static final double PT1 = 0.25;
    /** Width of the tuff fringe round each rind patch, in patch-field units. */
    static final double EDGE = 0.10;
    /** Under-crust thickness: 1 block below this size, 2 from it. */
    static final int TUFF_THICK_SIZE = 8;
    /** The crust pass may re-skin at most this share of the eligible cover mask cells (upper half only). */
    static final double MASK_RESKIN_MAX = 0.40;

    /** Share of smooth sky stone in the body mix. */
    static final double SMOOTH_SHARE = 0.15;
    /** Share of cobbled deepslate in the spikes. */
    static final double SPIKE_DEEPSLATE_SHARE = 0.30;
    /** Chance that a crown top cell carries a small certus bud. */
    static final double BUD_CHANCE = 0.02;

    /** Root: horizontal radius is ROOT_RADIUS * Rh, depth is ceil(1.3 * RDN) - 2 blocks under the cover mask floor. */
    static final double ROOT_RADIUS = 0.8;
    static final int ROOT_DEPTH = (int) Math.ceil(1.3 * RDN) - 2;

    /** Spikes: 2 + floor(s / 4), at most MAX_SPIKES, 1 to 3 blocks tall, 1 to 2 columns wide. */
    static final int MAX_SPIKES = 6;
    /** Crown: this many sectors, one more from CROWN4_SIZE up. One sector is a raised shoulder. */
    static final int CROWN_SECTORS = 3;
    static final int CROWN4_SIZE = 8;
    static final double SHOULDER_BOOST = 0.30;
    static final double SECTOR_JITTER = 0.20;
    static final double NOTCH_FACTOR = 0.75;
    static final double NOTCH_WIDTH = 0.7;

    /** Salts that split the seed into independent streams. PROFILE, EGG and DECAY (001..003) belong to the placer. */
    static final long SALT_DECAY = 0x51A7E003L;
    static final long SALT_LUMP = 0x51A7E004L;
    static final long SALT_SPIKE = 0x51A7E005L;
    static final long SALT_BODY = 0x51A7E006L;
    static final long SALT_TUFF = 0x51A7E007L;
    static final long SALT_CROWN = 0x51A7E008L;
    static final long SALT_ACCENT = 0x51A7E009L;
    static final long SALT_ROLL = 0x51A7E00AL;

    private MeteorsAe2SiteGeometry() {}

    // ------------------------------------------------------------------ types

    /** What a cell of the site is made of. ROOM is air, floor and buds (the placer's existing room code). */
    enum Layer { ROOM, CALCITE, SEAL, ROOT, BODY, TUFF, RIND, SPIKE, OUTSIDE }

    /** Absolute block box, inclusive. Component order matches MeteorsAe2SitePlacer.Plan. */
    record Box(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        boolean contains(BlockPos pos) {
            return contains(pos.getX(), pos.getY(), pos.getZ());
        }
    }

    // ------------------------------------------------------------------ size curves

    /** 0 at size 2, 1 at size 12 and up. */
    static double t(int s) {
        return Math.max(0.0, Math.min(1.0, (s - 2) / 10.0));
    }

    static double rh(int s) {
        return RH0 + RH1 * t(s);
    }

    static double rup(int s) {
        return RUP0 + RUP1 * t(s);
    }

    static double rdn() {
        return RDN;
    }

    /** The radius radiusForSize returns: the depth rule (centreY - ceil(1.12 r) >= minBuild + 2) uses it unchanged. */
    static float siteRadius(int s) {
        return (float) Math.max(MIN_SITE_RADIUS, rh(s));
    }

    /** Rind coverage of the skin at this size. */
    static double rindCover(int s) {
        return PCD0 + PCD1 * t(s);
    }

    /** Chance a sub-skin cell under a patch is tuff. */
    static double tuffChance(int s) {
        return PT0 + PT1 * t(s);
    }

    /** Under-crust thickness in blocks. */
    static int tuffThickness(int s) {
        return s < TUFF_THICK_SIZE ? 1 : 2;
    }

    /** Spike count for a size. */
    static int spikeCount(int s) {
        return Math.min(MAX_SPIKES, 2 + s / 4);
    }

    // ------------------------------------------------------------------ frozen centre and bowl prediction

    /** Predicted OMM bowl radius for blast power P. */
    static int bowlRadius(int blastPower) {
        return Math.max(3, Math.round(0.85f * blastPower));
    }

    /** Predicted OMM bowl depth for blast power P. */
    static int bowlDepth(int blastPower) {
        return (int) Math.ceil(0.55 * bowlRadius(blastPower));
    }

    /** Burial depth: 2 for sizes 2 to 4, 1 for 5 to 9, 0 from 10 up; one more on rough ground. */
    static int burial(int s, boolean rough) {
        int b = s <= 4 ? 2 : s <= 9 ? 1 : 0;
        return rough ? b + 1 : b;
    }

    /** DESIGN 3.2 centre height: groundY - Db - B + 1. Not used by the placer while the old formula is kept (Q-B2 A). */
    static int centreY(int groundY, int s, int blastPower, boolean rough) {
        return groundY - bowlDepth(blastPower) - burial(s, rough) + 1;
    }

    // ------------------------------------------------------------------ crater bowl (expose 2026-11-21)

    /** Rows above the ground the bowl carve clears (trees, shrubs), then the rough-ground allowance on top. */
    static final int CARVE_UP = 3;
    static final int CARVE_ROUGH = 6;

    /** Bowl depth under the ground: ceil(Rup) + 1. The bowl floor top at the centre column is g - Db. */
    static int siteDb(int s) {
        return (int) Math.ceil(rup(s)) + 1;
    }

    /** Bowl radius at ground level: clamp(round(1.6 Rh) + 1, 6, 11). */
    static int bowlR(int s) {
        return Math.max(6, Math.min(11, Math.round((float) (1.6 * rh(s))) + 1));
    }

    /** Site centre for a ground height: the crown stands clear of the bowl floor (C = g - Db + 1). */
    static int centreY2(int groundY, int s) {
        return groundY - siteDb(s) + 1;
    }

    /** Bowl surface height at horizontal distance d from the centre column (paraboloid, floor g - Db, rim g). */
    static double bowlSurface(int groundY, int s, double d) {
        double rb = bowlR(s);
        return groundY - siteDb(s) * (1.0 - Math.min(1.0, (d * d) / (rb * rb)));
    }

    /** Horizontal reach of the write box including the bowl. */
    static int carveReach(int s) {
        return Math.max(reach(s), bowlR(s));
    }

    /** The site box widened to hold the bowl: x and z to carveReach, y from the bowl floor to the carve ceiling. */
    static Box carveBox(BlockPos centre, int groundY, int s) {
        Box b = box(centre, s);
        int reach = carveReach(s);
        return new Box(centre.getX() - reach, centre.getX() + reach,
                Math.min(b.minY(), groundY - siteDb(s)), Math.max(b.maxY(), groundY + CARVE_UP + CARVE_ROUGH),
                centre.getZ() - reach, centre.getZ() + reach);
    }

    // ------------------------------------------------------------------ write box

    /** The only area any write may touch. x and z: C +- (ceil(Rh) + 1); y: C.y - ceil(1.3 Rdn) - 1 to C.y + ceil(Rup) + 3. */
    static Box box(int cx, int cy, int cz, int s) {
        int reach = reach(s);
        return new Box(cx - reach, cx + reach, cy + minDy(), cy + maxDy(s), cz - reach, cz + reach);
    }

    static Box box(BlockPos centre, int s) {
        return box(centre.getX(), centre.getY(), centre.getZ(), s);
    }

    /** Horizontal reach of the box from C. */
    static int reach(int s) {
        return (int) Math.ceil(rh(s)) + 1;
    }

    /** Lowest offset below C a write may touch (negative). */
    static int minDy() {
        return -((int) Math.ceil(1.3 * RDN) + 1);
    }

    /** Highest offset above C a write may touch. */
    static int maxDy(int s) {
        return (int) Math.ceil(rup(s)) + 3;
    }

    // ------------------------------------------------------------------ fixed regions (no size, no seed)

    static int cheb(int dx, int dy, int dz) {
        return Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
    }

    /** The 3x3x3 block of room, floor and the layer above the room (cheb <= 1). */
    static boolean inRoom(int dx, int dy, int dz) {
        return cheb(dx, dy, dz) <= 1;
    }

    /** The 98-cell lining, 2 from C. */
    static boolean inShell(int dx, int dy, int dz) {
        return cheb(dx, dy, dz) == 2;
    }

    /** The 194-cell seal: 3 from C below C.y + 3, plus the roof layer at C.y + 3 within 2 on x and z. */
    static boolean inCoverMask(int dx, int dy, int dz) {
        int c = cheb(dx, dy, dz);
        if (c != 3) {
            return false;
        }
        if (dy < 3) {
            return true;
        }
        return Math.abs(dx) <= 2 && Math.abs(dz) <= 2;
    }

    /** The 9 roof cells next to C. They stay sky stone whatever the crust does. */
    static boolean isRoofCore(int dx, int dy, int dz) {
        return dy == 3 && Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
    }

    /** Sky stone root under the cover mask floor (C.y - 3): a blunt cone, always sky stone. */
    static boolean inRoot(int dx, int dy, int dz, int s) {
        int u = -3 - dy;
        if (u < 1 || u > ROOT_DEPTH) {
            return false;
        }
        double r0 = ROOT_RADIUS * rh(s);
        double v = (u - 1) / (double) ROOT_DEPTH;
        return (dx * dx + dz * dz) / (r0 * r0) + v * v <= 1.0;
    }

    // ------------------------------------------------------------------ hashing

    private static long mix(long seed, long salt) {
        long z = seed + salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static long fin(long h) {
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return h ^ (h >>> 31);
    }

    /** Per-cell value in [0, 1) from the seed, a salt and a cell. */
    static double hash01(long seed, long salt, int x, int y, int z) {
        long h = mix(seed, salt);
        h = fin(h + x * 0x632BE59BD9B4E019L);
        h = fin(h + y * 0x9E3779B97F4A7C15L);
        h = fin(h + z * 0xD1B54A32D192ED03L);
        return (h >>> 11) * 0x1.0p-53;
    }

    /** The patch field: one value per 2x2x2 lattice cell, so crust forms patches, not single blocks. In [0, 1). */
    static double patch(long seed, int dx, int dy, int dz) {
        return hash01(seed, SALT_LUMP, dx >> 1, dy >> 1, dz >> 1);
    }

    /** The roll MeteorsAe2SiteBlocks.forLayer takes (body smooth share, spike deepslate share). In [0, 1). */
    static double roll(long seed, int dx, int dy, int dz) {
        return hash01(seed, SALT_ROLL, dx, dy, dz);
    }

    // ------------------------------------------------------------------ the shape (everything that depends on seed and size)

    /**
     * Seed and size resolved once: crown sectors, spikes. Cheap to keep around; build it once per site and ask it for
     * every cell. The static convenience methods below keep the last one per thread.
     */
    static final class Shape {
        final long seed;
        final int size;
        private final double rh;
        private final double rup;
        private final double rdn;
        private final int sectors;
        private final double sectorOffset;
        private final double[] sectorFactor;
        private final int reach;
        private final int dyMin;
        private final int dyMax;
        private final Set<Integer> spikeCells = new HashSet<>();

        Shape(long seed, int size) {
            this.seed = seed;
            this.size = size;
            this.rh = MeteorsAe2SiteGeometry.rh(size);
            this.rup = MeteorsAe2SiteGeometry.rup(size);
            this.rdn = RDN;
            this.sectors = size >= CROWN4_SIZE ? CROWN_SECTORS + 1 : CROWN_SECTORS;
            this.sectorOffset = hash01(seed, SALT_CROWN, 0, 0, 0) * 2.0 * Math.PI;
            this.sectorFactor = new double[sectors];
            int shoulder = Math.min(sectors - 1, (int) (hash01(seed, SALT_CROWN, 2, 0, 0) * sectors));
            for (int i = 0; i < sectors; i++) {
                double f = 1.0 + (hash01(seed, SALT_CROWN, 1, i, 0) - 0.5) * SECTOR_JITTER;
                sectorFactor[i] = i == shoulder ? f + SHOULDER_BOOST : f;
            }
            this.reach = MeteorsAe2SiteGeometry.reach(size);
            this.dyMin = MeteorsAe2SiteGeometry.minDy();
            this.dyMax = MeteorsAe2SiteGeometry.maxDy(size);
            buildSpikes();
        }

        // -------------------------------------------------------------- body

        /** Height factor of the crown at a horizontal offset: sector bias, the raised shoulder, and notches at sector edges. */
        private double crownFactor(int dx, int dz) {
            if (dx == 0 && dz == 0) {
                return sectorFactor[0];
            }
            double twoPi = 2.0 * Math.PI;
            double a = StrictMath.atan2(dz, dx) + Math.PI - sectorOffset;
            a = a - Math.floor(a / twoPi) * twoPi;
            double w = twoPi / sectors;
            int idx = Math.min(sectors - 1, (int) (a / w));
            double frac = a / w - idx;
            double factor = sectorFactor[idx];
            double rr = Math.sqrt((double) dx * dx + (double) dz * dz);
            if (rr >= 2.5 && Math.min(frac, 1.0 - frac) * w * rr < NOTCH_WIDTH) {
                factor *= NOTCH_FACTOR;
            }
            return factor;
        }

        /** The raw noisy squat lump, before the fixed layers take their cells. */
        private boolean ellipsoid(int dx, int dy, int dz) {
            if (Math.abs(dx) > reach || Math.abs(dz) > reach || dy < dyMin || dy > dyMax) {
                return false;
            }
            double ry = dy > 0 ? rup * crownFactor(dx, dz) : rdn;
            double e = (dx * dx + dz * dz) / (rh * rh) + (dy * dy) / (ry * ry);
            double n = hash01(seed, SALT_BODY, dx, dy, dz) * 2.0 - 1.0;
            return e <= 1.0 + NOISE * n;
        }

        /** A body cell: inside the lump and not already room, lining, seal or root. */
        boolean inBody(int dx, int dy, int dz) {
            if (cheb(dx, dy, dz) <= 2 || inCoverMask(dx, dy, dz) || inRoot(dx, dy, dz, size)) {
                return false;
            }
            return ellipsoid(dx, dy, dz);
        }

        /** Solid for depth purposes: the room and lining count as solid (the room is enclosed, never an exterior). */
        private boolean solid(int dx, int dy, int dz) {
            if (cheb(dx, dy, dz) <= 2 || inCoverMask(dx, dy, dz) || inRoot(dx, dy, dz, size)) {
                return true;
            }
            return ellipsoid(dx, dy, dz);
        }

        /**
         * Whole blocks from this cell to the nearest exterior along the six axes, 0 for an exposed face, capped at 4.
         * Cells outside the body count as exterior. Geometry only, never a world read.
         */
        int depth(int dx, int dy, int dz) {
            int best = 4;
            int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] d : dirs) {
                int k = 1;
                while (k <= best && solid(dx + d[0] * k, dy + d[1] * k, dz + d[2] * k)) {
                    k++;
                }
                best = Math.min(best, k - 1);
                if (best == 0) {
                    return 0;
                }
            }
            return best;
        }

        // -------------------------------------------------------------- crust

        private Layer crust(int dx, int dy, int dz, Layer base, boolean mask) {
            int d = depth(dx, dy, dz);
            if (d > tuffThickness(size)) {
                return base;
            }
            double f = patch(seed, dx, dy, dz);
            double rind = rindCover(size);
            double edge = rind + EDGE;
            if (mask) {
                // The crust pass may only re-skin this share of the cover mask.
                rind = Math.min(rind, MASK_RESKIN_MAX);
                edge = Math.min(edge, MASK_RESKIN_MAX);
            }
            if (d == 0) {
                if (f < rind) {
                    return Layer.RIND;
                }
                return f < edge ? Layer.TUFF : base;
            }
            if (f < edge && hash01(seed, SALT_TUFF, dx, dy, dz) < tuffChance(size)) {
                return Layer.TUFF;
            }
            return base;
        }

        // -------------------------------------------------------------- layers

        /** The layer of one cell, offsets from C. */
        Layer layer(int dx, int dy, int dz) {
            int c = cheb(dx, dy, dz);
            if (c <= 1) {
                return Layer.ROOM;
            }
            if (c == 2) {
                return Layer.CALCITE;
            }
            if (inCoverMask(dx, dy, dz)) {
                // Upper half only, never the bottom layer (dy -3) or the roof cells beside C.
                if (dy >= -1 && !isRoofCore(dx, dy, dz)) {
                    return crust(dx, dy, dz, Layer.SEAL, true);
                }
                return Layer.SEAL;
            }
            if (inRoot(dx, dy, dz, size)) {
                return Layer.ROOT;
            }
            if (ellipsoid(dx, dy, dz)) {
                return crust(dx, dy, dz, Layer.BODY, false);
            }
            return spikeCells.contains(pack(dx, dy, dz)) ? Layer.SPIKE : Layer.OUTSIDE;
        }

        /**
         * True for an empty cell sitting on a crown top (a body, tuff or rind cell directly below, dy >= 1) that carries a
         * small certus bud, about 2% of them. The placer checks the cell is still air.
         */
        boolean budAbove(int dx, int dy, int dz) {
            if (dy < 1 || layer(dx, dy, dz) != Layer.OUTSIDE) {
                return false;
            }
            Layer below = layer(dx, dy - 1, dz);
            if (below != Layer.BODY && below != Layer.TUFF && below != Layer.RIND) {
                return false;
            }
            return hash01(seed, SALT_ACCENT, dx, dy, dz) < BUD_CHANCE;
        }

        // -------------------------------------------------------------- spikes

        private static int pack(int dx, int dy, int dz) {
            return ((dx + 64) << 14) | ((dy + 64) << 7) | (dz + 64);
        }

        private void buildSpikes() {
            int count = spikeCount(size);
            for (int i = 0; i < count; i++) {
                double theta = hash01(seed, SALT_SPIKE, i, 0, 0) * 2.0 * Math.PI;
                double rho = rh * (0.35 + 0.5 * hash01(seed, SALT_SPIKE, i, 1, 0));
                int sx = (int) Math.floor(StrictMath.cos(theta) * rho + 0.5);
                int sz = (int) Math.floor(StrictMath.sin(theta) * rho + 0.5);
                int len = 1 + (int) (hash01(seed, SALT_SPIKE, i, 2, 0) * 3.0);
                addSpikeColumn(sx, sz, len);
                if (hash01(seed, SALT_SPIKE, i, 3, 0) < 0.5) {
                    int dir = (int) (hash01(seed, SALT_SPIKE, i, 4, 0) * 4.0);
                    int ox = dir == 0 ? 1 : dir == 1 ? -1 : 0;
                    int oz = dir == 2 ? 1 : dir == 3 ? -1 : 0;
                    addSpikeColumn(sx + ox, sz + oz, Math.max(1, len - 1));
                }
            }
        }

        /** Stacks len blocks on the highest solid cell of a column (never above the box, never beyond reach). */
        private void addSpikeColumn(int sx, int sz, int len) {
            if (Math.abs(sx) > reach || Math.abs(sz) > reach) {
                return;
            }
            int top = Integer.MIN_VALUE;
            for (int dy = dyMax; dy >= 1; dy--) {
                if (solid(sx, dy, sz)) {
                    top = dy;
                    break;
                }
            }
            if (top == Integer.MIN_VALUE) {
                return;
            }
            for (int k = 1; k <= len; k++) {
                int dy = top + k;
                if (dy > dyMax) {
                    break;
                }
                spikeCells.add(pack(sx, dy, sz));
            }
        }
    }

    // ------------------------------------------------------------------ convenience (keeps the last shape per thread)

    private static final ThreadLocal<Shape> LAST = new ThreadLocal<>();

    /** The shape for a seed and size. Reuses the last one built on this thread. */
    static Shape shape(long seed, int s) {
        Shape last = LAST.get();
        if (last != null && last.seed == seed && last.size == s) {
            return last;
        }
        Shape made = new Shape(seed, s);
        LAST.set(made);
        return made;
    }

    static Layer layer(long seed, int dx, int dy, int dz, int s) {
        return shape(seed, s).layer(dx, dy, dz);
    }

    static boolean inBody(long seed, int dx, int dy, int dz, int s) {
        return shape(seed, s).inBody(dx, dy, dz);
    }

    static int depth(long seed, int dx, int dy, int dz, int s) {
        return shape(seed, s).depth(dx, dy, dz);
    }
}
