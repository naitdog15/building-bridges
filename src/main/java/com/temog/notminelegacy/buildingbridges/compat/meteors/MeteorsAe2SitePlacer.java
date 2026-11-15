package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Builds a small-scale copy of Applied Energistics' landed meteorite site where an AE2 meteor hit the ground:
 * a smooth bowl, a dark sky stone egg half sunk in it, a sealed room with a certus floor and one mysterious cube,
 * rubble around the rim and chewed-up ground. This is a port of AE2's MeteoritePlacer (same inequalities and
 * probability tables) scaled down; it uses only vanilla and Forge types and reaches AE2 blocks by registry name.
 *
 * Two calls, on purpose:
 * <ul>
 *   <li>plan() reads the world and writes nothing. It is called before the explosion so it sees untouched terrain.</li>
 *   <li>apply() writes the site in one synchronous, hard-capped pass (DECISIONS D14).</li>
 * </ul>
 *
 * Rules every write follows:
 * <ul>
 *   <li>Blocks in the ohmymeteors:meteor_explosion_safe tag, unbreakable blocks (destroy speed below 0) and block
 *       entities are never overwritten and are counted as skipped.</li>
 *   <li>Writes stay inside the build height and inside chunks that are already loaded. No chunk is ever loaded here.</li>
 *   <li>No chests, no OMM rock, no item purge, no biome reads (DECISIONS D1, D7, D10).</li>
 * </ul>
 *
 * Randomness: plan() and apply() derive their random streams from the seed only, so the same seed at the same spot
 * repeats the same site (/bb meteors place ae2 relies on this).
 */
public final class MeteorsAe2SitePlacer {
    /** Why plan() refused to build a site. The caller then lets the meteor land as plain Oh My Meteors. */
    public enum Reject { BLOCKS_MISSING, CHUNKS_NOT_LOADED, SUBMERGED, NO_GROUND, TOO_HIGH, TOO_LOW, PROTECTED_CORE }

    /**
     * A site that passed all checks. The box is the whole area apply() may touch (body, bowl and rubble ring),
     * clamped to the build height. maxY is the top of the bowl carve (highest sampled ground + 3); the rubble step
     * works on centre-relative rows (centre Y - (ceil(r) + 2) up to centre Y + ceil(r) + 10) that may reach above it.
     * The box is not trimmed to loaded chunks; every write is checked against loaded chunks one cell at a time.
     */
    public record Plan(MeteorsAe2SiteSettings settings, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        /** The centre column plus four points on the bowl rim along the axes, all at the ground height. */
        public List<BlockPos> probePoints() {
            BlockPos c = settings.centre();
            int y = settings.groundY();
            int r = settings.bowlRadius();
            List<BlockPos> out = new ArrayList<>(5);
            out.add(new BlockPos(c.getX(), y, c.getZ()));
            out.add(new BlockPos(c.getX() + r, y, c.getZ()));
            out.add(new BlockPos(c.getX() - r, y, c.getZ()));
            out.add(new BlockPos(c.getX(), y, c.getZ() + r));
            out.add(new BlockPos(c.getX(), y, c.getZ() - r));
            return out;
        }
    }

    /** Exactly one of the two is non-null. */
    public record PlanResult(Plan plan, Reject reject) {}

    /** What apply() did. changed counts blocks actually written. */
    public record ApplyResult(int changed, int protectedSkipped, boolean cubePlaced, boolean capped) {}

    /** The decision made by chooseProfile: bowl fill, pure flag and rubble table. */
    record Profile(MeteorsAe2CraterType craterType, boolean pure, MeteorsAe2Fallout.Table fallout) {}

    // ------------------------------------------------------------------ constants

    private static final TagKey<Block> EXPLOSION_SAFE =
            TagKey.create(Registries.BLOCK, new ResourceLocation("ohmymeteors", "meteor_explosion_safe"));
    private static final TagKey<Block> BYPASSES =
            TagKey.create(Registries.BLOCK, new ResourceLocation("ohmymeteors", "meteor_bypasses"));

    /** Below this body radius the cube room is not sealed by sky stone on all six faces. */
    private static final float MIN_SEALED_RADIUS = 2.65f;
    /** Hard sanity limit on the horizontal reach of a site, whatever the config says. */
    private static final int MAX_REACH = 48;
    private static final int NO_GROUND = Integer.MIN_VALUE;

    /** Salts that split the seed into independent random streams. */
    private static final long SALT_PROFILE = 0x51A7E001L;
    private static final long SALT_EGG = 0x51A7E002L;
    private static final long SALT_DECAY = 0x51A7E003L;

    private MeteorsAe2SitePlacer() {}

    // ------------------------------------------------------------------ size mapping

    /**
     * Body radius for an Oh My Meteors size: linear between the configured minimum radius at the smallest size that can
     * roll (ae2VariantMinSize) and the maximum radius at the largest (ae2VariantMaxSize), clamped. A range of one size
     * gives the minimum radius.
     */
    public static float radiusForSize(int ommSize) {
        double min = MeteorsCompatConfig.ae2VariantMinRadius();
        double max = Math.max(min, MeteorsCompatConfig.ae2VariantMaxRadius());
        int minSize = MeteorsCompatConfig.ae2VariantMinSize();
        int maxSize = MeteorsCompatConfig.ae2VariantMaxSize();
        double r;
        if (maxSize <= minSize) {
            r = min;
        } else {
            double t = (ommSize - minSize) / (double) (maxSize - minSize);
            t = Math.max(0.0, Math.min(1.0, t));
            r = min + (max - min) * t;
        }
        return Math.max(MIN_SEALED_RADIUS, (float) r);
    }

    // ------------------------------------------------------------------ the one biome-ready decision point

    /**
     * Picks the bowl fill, the pure flag and the rubble table. This is the ONLY place that decides them. Today it is
     * biome-blind (DECISIONS D1): the fill comes from the configured weights and the table is the default one. A later
     * biome-aware mode would replace this method and nothing else; level and centre are passed for that reason.
     */
    static Profile chooseProfile(ServerLevel level, BlockPos centre, RandomSource random) {
        List<MeteorsAe2CraterType> types = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, Integer> e : MeteorsCompatConfig.ae2VariantCraterWeights().entrySet()) {
            MeteorsAe2CraterType type = MeteorsAe2CraterType.parse(e.getKey());
            int w = e.getValue() == null ? 0 : e.getValue();
            if (type == null || w <= 0) {
                continue;
            }
            types.add(type);
            weights.add(w);
            total += w;
        }
        MeteorsAe2CraterType chosen = MeteorsAe2CraterType.NORMAL;
        if (total > 0) {
            int roll = random.nextInt(total);
            for (int i = 0; i < types.size(); i++) {
                roll -= weights.get(i);
                if (roll < 0) {
                    chosen = types.get(i);
                    break;
                }
            }
        }
        boolean pure = random.nextDouble() * 100.0 < MeteorsCompatConfig.ae2VariantPureCraterChancePercent();
        return new Profile(chosen, pure, MeteorsAe2Fallout.Table.DEFAULT);
    }

    // ------------------------------------------------------------------ plan

    /**
     * Reads the terrain around the impact and decides the site. Writes nothing and loads no chunk.
     *
     * @param impact  where the meteor hit; its Y may be several blocks above the ground
     * @param ommSize Oh My Meteors size of the meteor
     * @param seed    site seed
     */
    public static PlanResult plan(ServerLevel level, BlockPos impact, int ommSize, long seed) {
        if (!MeteorsAe2SiteBlocks.ready(false)) {
            return rejected(Reject.BLOCKS_MISSING);
        }
        float r = radiusForSize(ommSize);
        int ceilR = (int) Math.ceil(r);
        int cx = impact.getX();
        int cz = impact.getZ();

        // The ground scan below reads blocks, so the columns it touches must already be loaded.
        int sampleReach = ceilR + 1;
        if (!chunksLoaded(level, cx - sampleReach, cx + sampleReach, cz - sampleReach, cz + sampleReach)) {
            return rejected(Reject.CHUNKS_NOT_LOADED);
        }

        int topY = level.getMaxBuildHeight() - 1;
        // Impact Y can be several blocks above the ground (the meteor hitbox is large), so start a little above it.
        int g0 = groundY(level, cx, cz, Math.min(impact.getY() + 3, topY));
        if (g0 == NO_GROUND) {
            return rejected(Reject.NO_GROUND);
        }
        // A meteor that blew up in mid-air (OMM can explode on an entity hit) must not get a site on far-away ground.
        // The hitbox is large, so allow a gap that grows with the size.
        if (impact.getY() - g0 > (int) Math.ceil(0.9 * ommSize) + 6) {
            return rejected(Reject.TOO_HIGH);
        }
        // A wet impact is not turned into a site (DECISIONS D16): the meteor lands as plain Oh My Meteors.
        if (!level.getFluidState(new BlockPos(cx, Math.min(g0 + 1, topY), cz)).isEmpty()) {
            return rejected(Reject.SUBMERGED);
        }

        // Sample the ground over a square around the centre (AE2 MeteoriteStructure.java:102-127).
        // The scan returns the top SOLID block, and the mean / variance / min below use that Y directly (spec).
        int startY = Math.min(g0 + 6, topY);
        double sum = 0.0;
        int count = 0;
        int minSurface = Integer.MAX_VALUE;
        int maxSolid = g0;
        int[] surfaces = new int[(2 * ceilR + 1) * (2 * ceilR + 1)];
        for (int dx = -ceilR; dx <= ceilR; dx++) {
            for (int dz = -ceilR; dz <= ceilR; dz++) {
                int g = groundY(level, cx + dx, cz + dz, startY);
                if (g == NO_GROUND) {
                    continue;
                }
                surfaces[count++] = g;
                sum += g;
                minSurface = Math.min(minSurface, g);
                maxSolid = Math.max(maxSolid, g);
            }
        }
        if (count == 0) {
            return rejected(Reject.NO_GROUND);
        }
        double mean = sum / count;
        double variance = 0.0;
        for (int i = 0; i < count; i++) {
            double d = surfaces[i] - mean;
            variance += d * d;
        }
        variance /= count;
        int centerGround = (int) mean;
        if (variance > 5.0) {
            // Rough ground: dig deeper so the egg is not left hanging over a dip.
            centerGround -= (int) ((mean - minSurface) * 0.75);
        }
        int centerY = centerGround - ceilR - 1;
        if (centerY - (int) Math.ceil(1.12 * r) < level.getMinBuildHeight() + 2) {
            return rejected(Reject.TOO_LOW);
        }
        BlockPos centre = new BlockPos(cx, centerY, cz);

        // Site decisions. Draw order is fixed so a seed always gives the same answer.
        RandomSource profileRandom = RandomSource.create(mix(seed, SALT_PROFILE));
        Profile profile = chooseProfile(level, centre, profileRandom);
        boolean cubeRoll = profileRandom.nextDouble() * 100.0 < MeteorsCompatConfig.ae2VariantCubeChancePercent();
        boolean placeCube = cubeRoll && MeteorsAe2SiteBlocks.ready(true);
        boolean certusFloor = MeteorsCompatConfig.ae2VariantCertusFloor() && MeteorsAe2SiteBlocks.hasCertusFloor();

        // Bowl and rubble footprint.
        double curve = MeteorsCompatConfig.ae2VariantCraterCurve();
        double floorY = centerY - r + 1;
        int bowlRadius = (int) Math.ceil(Math.sqrt(Math.max(0.0, centerGround - floorY) / curve));
        bowlRadius = Math.max(1, Math.min(MAX_REACH, bowlRadius));
        double crater = falloutShell(r);
        int rubbleRadius = Math.min(MAX_REACH, (int) Math.ceil(Math.sqrt(2.5 * crater)) + 1);
        int footprint = Math.max(bowlRadius, rubbleRadius);

        // Every chunk under the body and the bowl must already be loaded. Rubble further out is clipped to loaded chunks.
        int bodyReach = (int) Math.ceil(1.2 * r) + 1;
        int reach = Math.max(bodyReach, bowlRadius);
        if (!chunksLoaded(level, cx - reach, cx + reach, cz - reach, cz + reach)) {
            return rejected(Reject.CHUNKS_NOT_LOADED);
        }

        // The core (room, floor, the layer above the room, and the centre) must not be protected.
        BlockPos.MutableBlockPos scan = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    scan.set(cx + dx, centerY + dy, cz + dz);
                    BlockState state = level.getBlockState(scan);
                    if (isProtected(level, scan, state)) {
                        return rejected(Reject.PROTECTED_CORE);
                    }
                }
            }
        }

        int eggDown = (int) Math.ceil(r / Math.sqrt(0.8)) + 1;
        int minY = Math.max(level.getMinBuildHeight(), centerY - Math.max(5, Math.max(eggDown, ceilR + 2)));
        int carveTop = maxSolid + 3;
        // maxY is the top of the bowl carve (maxSampledGround + 3, as the spec says). The rubble step uses its own
        // centre-relative rows (decayTop), so the box below does not claim to cover those rows.
        int maxY = Math.min(topY, carveTop);

        MeteorsAe2SiteSettings settings = new MeteorsAe2SiteSettings(centre, centerGround, r, profile.craterType(),
                profile.pure(), placeCube, certusFloor, bowlRadius, ommSize, seed);
        Plan plan = new Plan(settings, cx - footprint, cx + footprint, minY, maxY, cz - footprint, cz + footprint);
        return new PlanResult(plan, null);
    }

    // ------------------------------------------------------------------ apply

    /**
     * Writes the site. Order: bowl, egg with room and floor, certus floor and buds, cube, then rubble and pitting.
     * Only the last step stops at the configured change cap; the core always completes.
     */
    public static ApplyResult apply(ServerLevel level, Plan plan) {
        MeteorsAe2SiteSettings s = plan.settings();
        BlockState skyStone = MeteorsAe2SiteBlocks.skyStone();
        if (skyStone == null) {
            return new ApplyResult(0, 0, false, false);
        }
        Writer w = new Writer(level, MeteorsCompatConfig.ae2VariantMaxChanges());
        BlockPos centre = s.centre();
        int cx = centre.getX();
        int cy = centre.getY();
        int cz = centre.getZ();
        float r = s.radius();
        float r2 = r * r;
        int ceilR = (int) Math.ceil(r);
        MeteorsAe2CraterType crater = s.craterType();
        BlockState air = Blocks.AIR.defaultBlockState();

        // 1. Bowl. The ground inside it is carved away. Solid fillers line the bowl, liquid fillers form a shallow pool.
        BlockState filler = air;
        if (crater != MeteorsAe2CraterType.NONE) {
            if (crater != MeteorsAe2CraterType.NORMAL) {
                BlockState f = crater.fillerState();
                filler = f == null ? air : f;
            }
            carveBowl(level, w, s, plan.maxY(), filler, air);
        }

        // 2. Egg: the sky stone body, then the room (air) and the floor.
        int reach = (int) Math.ceil(r / Math.sqrt(0.7)) + 1;
        int dyMin = -((int) Math.ceil(r / Math.sqrt(0.8)) + 1);
        int dyMax = (int) Math.ceil(r / Math.sqrt(1.4)) + 1;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = dyMin; dy <= dyMax; dy++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (!inBody(dx, dy, dz, r2)) {
                        continue;
                    }
                    // The 3x3 column of room (dy 0, 1) and floor (dy -1) is handled below, whatever the inequality says.
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && dy >= -1 && dy <= 1) {
                        continue;
                    }
                    pos.set(cx + dx, cy + dy, cz + dz);
                    w.put(pos, skyStone, Block.UPDATE_CLIENTS);
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                // The room is a 3x3x2 cavity (the existing BB cores use the same shape).
                pos.set(cx + dx, cy, cz + dz);
                w.put(pos, air, Block.UPDATE_CLIENTS);
                pos.set(cx + dx, cy + 1, cz + dz);
                w.put(pos, air, Block.UPDATE_CLIENTS);
                if (!s.certusFloor()) {
                    pos.set(cx + dx, cy - 1, cz + dz);
                    w.put(pos, skyStone, Block.UPDATE_CLIENTS);
                }
            }
        }

        // 3. Certus floor. Index 0 is the plain block; the others are budding blocks that may carry a bud above them.
        if (s.certusFloor()) {
            List<BlockState> choices = MeteorsAe2SiteBlocks.certusFloorChoices();
            List<BlockState> buds = MeteorsAe2SiteBlocks.buds();
            RandomSource eggRandom = RandomSource.create(mix(s.seed(), SALT_EGG));
            if (!choices.isEmpty()) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int index = eggRandom.nextInt(choices.size());
                        pos.set(cx + dx, cy - 1, cz + dz);
                        w.put(pos, choices.get(index), Block.UPDATE_CLIENTS);
                        if (index != 0 && (dx != 0 || dz != 0) && eggRandom.nextFloat() <= 0.7f && !buds.isEmpty()) {
                            BlockState bud = buds.get(eggRandom.nextInt(buds.size()));
                            pos.set(cx + dx, cy, cz + dz);
                            w.put(pos, bud, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }

        // 4. The mysterious cube at the exact centre. No chest and no loose presses.
        boolean cubePlaced = false;
        if (s.placeCube()) {
            BlockState cube = MeteorsAe2SiteBlocks.cube();
            if (cube != null) {
                w.put(centre, cube, Block.UPDATE_ALL);
                cubePlaced = level.getBlockState(centre).is(cube.getBlock());
            }
        }

        // 5. Rubble ring and surface pitting. This is the only step the change cap can stop. A pure crater is a clean
        // bowl, so it gets neither slumping, rubble nor pitting.
        if (crater != MeteorsAe2CraterType.NONE && !s.pureCrater()) {
            decay(level, w, s, skyStone, r2, ceilR);
        }
        return new ApplyResult(w.changed, w.protectedSkipped, cubePlaced, w.capped);
    }

    private static void carveBowl(ServerLevel level, Writer w, MeteorsAe2SiteSettings s, int topY,
                                  BlockState filler, BlockState air) {
        BlockPos centre = s.centre();
        int cx = centre.getX();
        int cy = centre.getY();
        int cz = centre.getZ();
        double curve = MeteorsCompatConfig.ae2VariantCraterCurve();
        double h = cy - s.radius() + 1;
        int jFloor = Math.max(level.getMinBuildHeight(), cy - 5);
        int jTop = Math.min(level.getMaxBuildHeight() - 1, topY);
        int bowl = s.bowlRadius();
        MeteorsAe2CraterType type = s.craterType();
        // Obsidian, snow and ice line the bowl; lava and water make a shallow pool. The egg is written after the bowl
        // and covers the middle of it, so the lining and pool are what stays visible around the egg.
        boolean liner = type == MeteorsAe2CraterType.OBSIDIAN || type == MeteorsAe2CraterType.SNOW
                || type == MeteorsAe2CraterType.ICE;
        boolean pool = type == MeteorsAe2CraterType.LAVA || type == MeteorsAe2CraterType.WATER;
        boolean fillerIsAir = filler == air || filler.isAir();
        // The pool surface stays two blocks under the mean ground so it sits inside the bowl and does not brim over.
        int poolTop = s.groundY() - 2;
        float r2 = s.radius() * s.radius();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = -bowl; i <= bowl; i++) {
            for (int k = -bowl; k <= bowl; k++) {
                if (!w.loaded(cx + i, cz + k)) {
                    continue;
                }
                // A cell is carved when j > h + (dx^2 + dz^2) * curve (a paraboloid bowl).
                double limit = h + (double) (i * i + k * k) * curve;
                int jStart = Math.max(jFloor, (int) Math.floor(limit) + 1);
                // Is the cell under the carve solid ground? Read before carving; the carve never touches it.
                boolean floorSolid = false;
                int jBelow = jStart - 1;
                if (!fillerIsAir && jStart <= jTop && jBelow >= level.getMinBuildHeight()) {
                    pos.set(cx + i, jBelow, cz + k);
                    floorSolid = level.getBlockState(pos).isSolid();
                }
                for (int j = jStart; j <= jTop; j++) {
                    pos.set(cx + i, j, cz + k);
                    if (pool && floorSolid && j <= poolTop) {
                        w.put(pos, filler, Block.UPDATE_CLIENTS);
                    } else {
                        w.put(pos, air, Block.UPDATE_CLIENTS);
                    }
                }
                // Line the bowl with the solid filler, except where the egg will cover it anyway.
                if (liner && floorSolid && !inBody(i, jBelow - cy, k, r2)) {
                    pos.set(cx + i, jBelow, cz + k);
                    w.put(pos, filler, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /**
     * Collapse, rubble and pitting around the bowl (AE2 MeteoritePlacer.decay, with the box shrunk to this site).
     * Cells of the egg and the core are skipped so slumping and pits can never open the sealed room.
     */
    private static void decay(ServerLevel level, Writer w, MeteorsAe2SiteSettings s,
                              BlockState skyStone, float r2, int ceilR) {
        BlockPos centre = s.centre();
        int cx = centre.getX();
        int cy = centre.getY();
        int cz = centre.getZ();
        double crater = falloutShell(s.radius());
        int rubbleRadius = Math.min(MAX_REACH, (int) Math.ceil(Math.sqrt(2.5 * crater)) + 1);
        int jLow = Math.max(level.getMinBuildHeight(), cy - (ceilR + 2));
        int jHigh = Math.min(level.getMaxBuildHeight() - 1, cy + ceilR + 10);
        double fallChance = MeteorsCompatConfig.ae2VariantFalloutChancePercent() / 100.0;
        double pitChance = MeteorsCompatConfig.ae2VariantPitChancePercent() / 100.0;
        MeteorsAe2Fallout.Table table = MeteorsAe2Fallout.Table.DEFAULT;
        RandomSource random = RandomSource.create(mix(s.seed(), SALT_DECAY));

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos down = new BlockPos.MutableBlockPos();
        for (int i = cx - rubbleRadius; i <= cx + rubbleRadius; i++) {
            for (int k = cz - rubbleRadius; k <= cz + rubbleRadius; k++) {
                if (w.capped) {
                    return;
                }
                if (!w.loaded(i, k)) {
                    continue;
                }
                for (int j = jLow; j <= jHigh; j++) {
                    int dx = i - cx;
                    int dy = j - cy;
                    int dz = k - cz;
                    if (isCore(dx, dy, dz) || inBody(dx, dy, dz, r2)) {
                        continue;
                    }
                    pos.set(i, j, k);
                    BlockState state = level.getBlockState(pos);
                    up.set(i, j + 1, k);
                    BlockState stateUp = level.getBlockState(up);
                    double dist2 = (double) dx * dx + (double) dy * dy + (double) dz * dz;
                    if (state.canBeReplaced() && state.getFluidState().isEmpty()) {
                        if (!stateUp.isAir() && stateUp.getFluidState().isEmpty()
                                && !isProtected(level, up, stateUp) && !stateUp.hasBlockEntity()) {
                            // Overhang collapse: copy the block above one step down.
                            w.putCapped(pos, stateUp, Block.UPDATE_CLIENTS);
                            if (w.capped) {
                                return;
                            }
                        } else {
                            down.set(i, j - 1, k);
                            BlockState below = level.getBlockState(down);
                            if (!below.canBeReplaced() && !below.isAir()) {
                                // Rubble sits on the ground in a spherical shell around the site.
                                double extra = random.nextDouble() * 0.6;
                                double height = crater * (extra + 0.2) - Math.abs(dist2 - crater * 1.7);
                                if (height > 0.0 && random.nextDouble() < fallChance) {
                                    w.putCapped(pos, MeteorsAe2Fallout.randomFall(table, random), Block.UPDATE_CLIENTS);
                                    if (w.capped) {
                                        return;
                                    }
                                }
                            }
                        }
                    } else if (stateUp.isAir() && random.nextDouble() < pitChance && dist2 < crater * 1.6) {
                        // Pit the exposed surface block.
                        w.putCapped(pos, MeteorsAe2Fallout.randomInset(table, random, skyStone), Block.UPDATE_CLIENTS);
                        if (w.capped) {
                            return;
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ geometry and world helpers

    /** AE2's "crater" constant, shrunk: (2r + offset)^2. A squared length. */
    private static double falloutShell(float r) {
        double real = 2.0 * r + MeteorsCompatConfig.ae2VariantFalloutOffset();
        return real * real;
    }

    /** AE2's egg inequality (MeteoritePlacer.java:241): wide belly, flatter dome. Strict, float radius. */
    private static boolean inBody(int dx, int dy, int dz, float r2) {
        return dx * dx * 0.7 + dy * dy * (dy > 0 ? 1.4 : 0.8) + dz * dz * 0.7 < r2;
    }

    /** The 3x3 column from the floor to the layer above the room. */
    private static boolean isCore(int dx, int dy, int dz) {
        return Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && dy >= -1 && dy <= 2;
    }

    /**
     * Height of the first block counted as ground when scanning down from startY: not air, no fluid, not replaceable
     * (grass, snow layer), and not in the ohmymeteors:meteor_bypasses tag (leaves, ice, snow), because a meteor goes
     * through those. NO_GROUND when nothing qualifies. Not a heightmap: heightmaps include leaves.
     */
    private static int groundY(ServerLevel level, int x, int z, int startY) {
        int top = Math.min(startY, level.getMaxBuildHeight() - 1);
        int bottom = level.getMinBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top, z);
        for (int y = top; y >= bottom; y--) {
            p.setY(y);
            BlockState state = level.getBlockState(p);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.canBeReplaced() || state.is(BYPASSES)) {
                continue;
            }
            return y;
        }
        return NO_GROUND;
    }

    /** True when every chunk under the block rectangle is loaded. Does not load anything. */
    private static boolean chunksLoaded(ServerLevel level, int minX, int maxX, int minZ, int maxZ) {
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Protected cells are never written: the Oh My Meteors explosion-safe tag, unbreakable blocks (bedrock, barriers,
     * portal frames) and block entities (chests, machines, spawners).
     */
    private static boolean isProtected(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) {
            return false;
        }
        return state.is(EXPLOSION_SAFE) || state.getDestroySpeed(level, pos) < 0.0F || state.hasBlockEntity();
    }

    private static PlanResult rejected(Reject reason) {
        return new PlanResult(null, reason);
    }

    /** SplitMix64 style mixing so nearby seeds and different salts give unrelated random streams. */
    private static long mix(long seed, long salt) {
        long z = seed + salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    // ------------------------------------------------------------------ the single write path

    /** All block writes go through here: protection, loaded chunks, build height, identical states and the cap. */
    private static final class Writer {
        private final ServerLevel level;
        private final int cap;
        int changed;
        int protectedSkipped;
        boolean capped;

        private int lastChunkX = Integer.MIN_VALUE;
        private int lastChunkZ = Integer.MIN_VALUE;
        private boolean lastLoaded;

        Writer(ServerLevel level, int cap) {
            this.level = level;
            this.cap = cap;
        }

        /** Is the column's chunk loaded? Remembers the last answer because neighbouring columns share a chunk. */
        boolean loaded(int x, int z) {
            int chunkX = x >> 4;
            int chunkZ = z >> 4;
            if (chunkX != lastChunkX || chunkZ != lastChunkZ) {
                lastChunkX = chunkX;
                lastChunkZ = chunkZ;
                lastLoaded = level.hasChunk(chunkX, chunkZ);
            }
            return lastLoaded;
        }

        /** Writes newState unless the cell is outside the world, unloaded, protected or already that state. */
        boolean put(BlockPos pos, BlockState newState, int flags) {
            if (level.isOutsideBuildHeight(pos.getY()) || !loaded(pos.getX(), pos.getZ())) {
                return false;
            }
            BlockState old = level.getBlockState(pos);
            if (old == newState) {
                return false;
            }
            if (isProtected(level, pos, old)) {
                protectedSkipped++;
                return false;
            }
            // An immutable copy: some block hooks keep the position they are given.
            if (!level.setBlock(pos.immutable(), newState, flags)) {
                return false;
            }
            changed++;
            return true;
        }

        /** Like put, but refuses (and sets capped) once the change cap is reached. Used by the rubble step only. */
        boolean putCapped(BlockPos pos, BlockState newState, int flags) {
            if (changed >= cap) {
                capped = true;
                return false;
            }
            return put(pos, newState, flags);
        }
    }
}
