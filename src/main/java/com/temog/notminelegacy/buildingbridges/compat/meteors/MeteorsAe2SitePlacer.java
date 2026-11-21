package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.Tags;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the Sky Stone meteor site (redesign 2026-11-21): a split-crown sky stone nodule buried where an AE2 meteor hit,
 * with a calcite-lined sealed room, an AE2 certus floor and one mysterious cube. Inside to outside: room, calcite lining,
 * sky stone seal, then the body with a tuff under-crust and a cobbled deepslate rind laid in patches. The shape is
 * decided by MeteorsAe2SiteGeometry; this class reads the world, checks the landing and writes the blocks. There is no
 * bowl, no crater fill and no rubble any more (rulings R6 and R8): Oh My Meteors' own blast makes the crater. It uses
 * only vanilla and Forge types and reaches AE2 blocks by registry name.
 *
 * Two calls, on purpose:
 * <ul>
 *   <li>plan() reads the world and writes nothing. It is called before the explosion so it sees untouched terrain.</li>
 *   <li>apply() writes the site in one synchronous pass (DECISIONS D14).</li>
 * </ul>
 *
 * Rules every write follows:
 * <ul>
 *   <li>Blocks in the ohmymeteors:meteor_explosion_safe tag, unbreakable blocks (destroy speed below 0) and block
 *       entities are never overwritten and are counted as skipped.</li>
 *   <li>Writes stay inside the build height, inside chunks that are already loaded and inside the geometry box. No chunk
 *       is ever loaded here.</li>
 *   <li>No chests, no OMM rock, no item purge, no biome reads (DECISIONS D1, D7, D10).</li>
 * </ul>
 *
 * Randomness: plan() and apply() derive their random streams from the seed only, so the same seed at the same spot
 * repeats the same site (/bb meteors place ae2 relies on this).
 */
public final class MeteorsAe2SitePlacer {
    /**
     * Why plan() refused to build a site, or why apply() refused to write one (LANDING, ENCLOSURE). The caller then lets
     * the meteor land as plain Oh My Meteors (natural) or diverts it (paid).
     */
    public enum Reject { BLOCKS_MISSING, CHUNKS_NOT_LOADED, SUBMERGED, NO_GROUND, TOO_HIGH, TOO_LOW, PROTECTED_CORE, REGION, LANDING, ENCLOSURE }

    /**
     * A site that passed all checks. The box is the whole area apply() may touch: MeteorsAe2SiteGeometry.box around
     * the centre. The settings' bowlRadius is ceil(Rh), the rim distance the region probes use (there is no bowl).
     * The box is not trimmed to loaded chunks; every write is checked against loaded chunks one cell at a time.
     *
     * <p>wet: the ground under the impact is a fluid floor (water or lava). fluidTopY: the highest fluid cell of the
     * impact column (the ground height when dry). paid: planned with forceMinimum (a paid rite meteor).
     */
    public record Plan(MeteorsAe2SiteSettings settings, int minX, int maxX, int minY, int maxY, int minZ, int maxZ,
                       boolean wet, int fluidTopY, boolean paid) {
        /** The dry form: not wet, not paid. */
        public Plan(MeteorsAe2SiteSettings settings, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this(settings, minX, maxX, minY, maxY, minZ, maxZ, false, settings.groundY(), false);
        }

        /** The centre column plus four points on the site rim along the axes, all at the ground height. */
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

    /** What apply did. changed counts blocks actually written. certusPlaced: at least one certus floor block stands. */
    public record ApplyResult(int changed, int protectedSkipped, boolean cubePlaced, boolean capped, boolean certusPlaced) {}

    /** The decision made by chooseProfile. The crater type is always NONE and fallout is retired (R8); kept for the plan shape. */
    record Profile(MeteorsAe2CraterType craterType, boolean pure, MeteorsAe2Fallout.Table fallout) {}

    // ------------------------------------------------------------------ constants

    private static final TagKey<Block> EXPLOSION_SAFE =
            TagKey.create(Registries.BLOCK, new ResourceLocation("ohmymeteors", "meteor_explosion_safe"));
    private static final TagKey<Block> BYPASSES =
            TagKey.create(Registries.BLOCK, new ResourceLocation("ohmymeteors", "meteor_bypasses"));
    /** Blocks the cosmetic passes never overwrite (kitty capsules and the like). A tag nobody defines matches nothing. */
    private static final TagKey<Block> SITE_PROTECTED =
            TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "meteor_site_protected"));

    private static final int NO_GROUND = Integer.MIN_VALUE;

    /**
     * Underwater sites (fluid-ice WP4, 2026-11-21): a landing on a water or lava floor is no longer refused as
     * SUBMERGED. The nodule sits on the fluid floor and may fill fluid cells; the sealed room stays fluid-free because
     * the lining is written first. A constant, because the BB config holder is outside this change; false restores
     * the old refusal exactly.
     */
    static final boolean UNDERWATER_SITES = true;

    /** Salts that split the seed into independent random streams. 004 and up belong to MeteorsAe2SiteGeometry. */
    private static final long SALT_PROFILE = 0x51A7E001L;
    private static final long SALT_EGG = 0x51A7E002L;

    /** Why the last apply() on this thread wrote nothing (LANDING or ENCLOSURE); null when it did not refuse. */
    private static final ThreadLocal<Reject> REFUSAL = new ThreadLocal<>();

    private MeteorsAe2SitePlacer() {}

    /**
     * The reason the most recent apply() on this thread refused to build and left the world untouched (LANDING or
     * ENCLOSURE), or null. The paid impact path reads it right after apply to divert the meteor.
     */
    static Reject lastRefusal() {
        return REFUSAL.get();
    }

    // ------------------------------------------------------------------ size mapping

    /**
     * Site radius for an Oh My Meteors size: the half-width of the nodule, from MeteorsAe2SiteGeometry (never below the
     * radius that keeps the 5x5x5 sealed room inside the body). The old MinRadius/MaxRadius config keys are inert.
     */
    public static float radiusForSize(int ommSize) {
        return MeteorsAe2SiteGeometry.siteRadius(ommSize);
    }

    // ------------------------------------------------------------------ the one biome-ready decision point

    /**
     * Picks the bowl fill, the pure flag and the rubble table. This is the ONLY place that decides them. The bowl,
     * crater types and fallout are retired (R8), so it answers NONE / not pure / default table and draws nothing from
     * the random. A later biome-aware mode would replace this method and nothing else; level and centre are passed for
     * that reason.
     */
    static Profile chooseProfile(ServerLevel level, BlockPos centre, RandomSource random) {
        return new Profile(MeteorsAe2CraterType.NONE, false, MeteorsAe2Fallout.Table.DEFAULT);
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
        return plan(level, impact, ommSize, seed, false);
    }

    /**
     * Like {@link #plan(ServerLevel, BlockPos, int, long)}. With forceMinimum (a paid rite meteor) the cube is placed
     * whatever ae2VariantCubeChancePercent says and the certus floor is on whatever ae2VariantCertusFloor says, as
     * long as the AE2 blocks exist. Natural meteors always pass false.
     */
    public static PlanResult plan(ServerLevel level, BlockPos impact, int ommSize, long seed, boolean forceMinimum) {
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
        // A wet impact (fluid on the floor): underwater sites are on (UNDERWATER_SITES), otherwise refused as before.
        boolean wet = !level.getFluidState(new BlockPos(cx, Math.min(g0 + 1, topY), cz)).isEmpty();
        // A meteor that blew up in mid-air (OMM can explode on an entity hit) must not get a site on far-away ground.
        // The hitbox is large, so allow a gap that grows with the size. An impact point inside the fluid column of a wet
        // floor is not in mid-air: the nodule sits on the fluid floor whatever the height of the hit in the water.
        boolean inFluid = wet && !level.getFluidState(impact).isEmpty();
        if (!inFluid && impact.getY() - g0 > (int) Math.ceil(0.9 * ommSize) + 6) {
            return rejected(Reject.TOO_HIGH);
        }
        if (wet && !UNDERWATER_SITES) {
            return rejected(Reject.SUBMERGED);
        }
        int fluidTopY = g0;
        if (wet) {
            // Highest fluid cell of the centre column (reads only, inside the already loaded sample columns).
            BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos(cx, g0 + 1, cz);
            while (up.getY() <= topY && !level.getFluidState(up).isEmpty()) {
                fluidTopY = up.getY();
                up.setY(up.getY() + 1);
            }
        }

        // Sample the ground over a square around the centre (AE2 MeteoriteStructure.java:102-127).
        // The scan returns the top SOLID block, and the mean / variance / min below use that Y directly (spec).
        int startY = Math.min(g0 + 6, topY);
        double sum = 0.0;
        int count = 0;
        int minSurface = Integer.MAX_VALUE;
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
            // Rough ground: dig deeper so the nodule is not left hanging over a dip.
            // Capped at 2 (expose 2026-11-21): the bowl carve clears the high columns, so the site must not sink further.
            centerGround -= Math.min(2, (int) ((mean - minSurface) * 0.75));
        }
        // Expose 2026-11-21: the centre sits Db - 1 under the ground so the crown stands in the carved bowl (C = g - Db + 1).
        int centerY = MeteorsAe2SiteGeometry.centreY2(centerGround, ommSize);
        if (centerY - (int) Math.ceil(1.12 * r) < level.getMinBuildHeight() + 2) {
            return rejected(Reject.TOO_LOW);
        }
        BlockPos centre = new BlockPos(cx, centerY, cz);

        // Site decisions. Draw order is fixed so a seed always gives the same answer.
        RandomSource profileRandom = RandomSource.create(mix(seed, SALT_PROFILE));
        Profile profile = chooseProfile(level, centre, profileRandom);
        boolean cubeRoll = profileRandom.nextDouble() * 100.0 < MeteorsCompatConfig.ae2VariantCubeChancePercent();
        boolean placeCube = (cubeRoll || forceMinimum) && MeteorsAe2SiteBlocks.ready(true);
        boolean certusFloor = (MeteorsCompatConfig.ae2VariantCertusFloor() || forceMinimum) && MeteorsAe2SiteBlocks.hasCertusFloor();

        // Every chunk under the write box must already be loaded.
        MeteorsAe2SiteGeometry.Box box = MeteorsAe2SiteGeometry.carveBox(centre, centerGround, ommSize);
        if (!chunksLoaded(level, box.minX(), box.maxX(), box.minZ(), box.maxZ())) {
            return rejected(Reject.CHUNKS_NOT_LOADED);
        }

        // The core (room, lining and the centre: the 5x5x5 around C) must not be protected.
        BlockPos.MutableBlockPos scan = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    scan.set(cx + dx, centerY + dy, cz + dz);
                    BlockState state = level.getBlockState(scan);
                    if (isProtected(level, scan, state)) {
                        return rejected(Reject.PROTECTED_CORE);
                    }
                }
            }
        }

        MeteorsAe2SiteSettings settings = new MeteorsAe2SiteSettings(centre, centerGround, r, profile.craterType(),
                profile.pure(), placeCube, certusFloor, MeteorsAe2SiteGeometry.bowlR(ommSize), ommSize, seed);
        Plan plan = new Plan(settings, box.minX(), box.maxX(), box.minY(), box.maxY(), box.minZ(), box.maxZ(),
                wet, fluidTopY, forceMinimum);
        return new PlanResult(plan, null);
    }

    // ------------------------------------------------------------------ apply

    /**
     * Writes the site. Order: checks (loaded, border, enclosure precheck, landing), the calcite lining, the room and
     * certus floor, the enclosure verify (roll back and refuse if it fails), the cube, the sky stone seal and root, then
     * the capped passes (body, tuff, rind, spikes, buds). Only the last group stops at the configured change cap; the
     * core always completes.
     *
     * <p>When a check fails nothing stays written, the result has changed 0 and no cube, and lastRefusal() says why.
     */
    public static ApplyResult apply(ServerLevel level, Plan plan) {
        REFUSAL.remove();
        MeteorsAe2SiteSettings s = plan.settings();
        BlockState skyStone = MeteorsAe2SiteBlocks.skyStone();
        BlockState calcite = MeteorsAe2SiteBlocks.calcite();
        if (skyStone == null || calcite == null) {
            return new ApplyResult(0, 0, false, false, false);
        }
        int size = s.ommSize();
        long seed = s.seed();
        BlockPos centre = s.centre();
        int cx = centre.getX();
        int cy = centre.getY();
        int cz = centre.getZ();
        BlockState air = Blocks.AIR.defaultBlockState();
        MeteorsAe2SiteGeometry.Box box = MeteorsAe2SiteGeometry.carveBox(centre, s.groundY(), size);

        // 0. Checks. Nothing is written until they pass.
        Reject refused = checkSite(level, centre, box, plan.wet());
        // Fluid found around the core after the blast (water pouring into the blast hole, or a buried pocket): the
        // blast has already happened, so refusing now would leave a crater with no site. Build it as a wet site
        // instead (user ruling 2026-11-21: wet sites are always built fully enclosed, never refused).
        boolean wet = plan.wet();
        if (refused == Reject.LANDING) {
            APPLY_LOGGER.info("[BuildingBridges] AE2 meteor site at {}: fluid around the core after the blast; building it as a wet site", centre.toShortString());
            wet = true;
            refused = null;
        }
        if (refused != null) {
            REFUSAL.set(refused);
            return new ApplyResult(0, 0, false, false, false);
        }

        Writer w = new Writer(level, MeteorsCompatConfig.ae2VariantMaxChanges(), box);
        // A wet site's nodule fills the fluid cells it covers (the room is sealed by the lining, which goes first).
        w.fillFluid = wet;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // 0b. The crater bowl: every weak block inside it goes (expose 2026-11-21). No random draws, so the seed streams
        // and the site blocks are the same with or without ONMM. Paid sites always carve; unpaid ones stop at the change cap.
        carveBowl(level, plan, w, wet, centre, s.groundY(), size);

        // 1. The calcite lining: the 98 cells at Chebyshev distance 2, never touched again.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (MeteorsAe2SiteGeometry.inShell(dx, dy, dz)) {
                        pos.set(cx + dx, cy + dy, cz + dz);
                        w.put(pos, calcite, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        // 2. The room (a 3x3x2 cavity: dy 0 and 1) and the floor under it (dy -1).
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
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
                int[] floorIndex = floorIndices(eggRandom, choices.size());
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int index = floorIndex[(dx + 1) * 3 + (dz + 1)];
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

        // 4. Enclosure verify. Re-read the lining and the floor; a skipped write, a protected cell or a liquid means the
        // room is not sealed, so the cube is not placed and everything written so far is put back.
        boolean sealed = enclosureStands(level, s, calcite, skyStone);
        // Wet sites (user ruling 2026-11-21): always built fully enclosed; keeping the room dry once it is opened is
        // the player's job. The lining is forced up to 3 times; the site is never refused or rolled back for a wet seal.
        boolean wetForced = false;
        if (!sealed && wet) {
            for (int attempt = 0; attempt < 3 && !sealed; attempt++) {
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        for (int dz = -2; dz <= 2; dz++) {
                            if (MeteorsAe2SiteGeometry.inShell(dx, dy, dz)) {
                                pos.set(cx + dx, cy + dy, cz + dz);
                                w.put(pos, calcite, Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        pos.set(cx + dx, cy, cz + dz);
                        if (!level.getFluidState(pos).isEmpty()) {
                            w.put(pos, air, Block.UPDATE_CLIENTS);
                        }
                        pos.set(cx + dx, cy + 1, cz + dz);
                        if (!level.getFluidState(pos).isEmpty()) {
                            w.put(pos, air, Block.UPDATE_CLIENTS);
                        }
                    }
                }
                sealed = enclosureStands(level, s, calcite, skyStone);
            }
            if (!sealed) {
                APPLY_LOGGER.warn("[BuildingBridges] AE2 wet site at {}: the room is not fully fluid-free after 3 forced linings; building it anyway (wet sites are never refused)", centre.toShortString());
                wetForced = true;
            }
        }
        if (!sealed && !wetForced) {
            int skipped = w.protectedSkipped;
            w.rollback();
            REFUSAL.set(Reject.ENCLOSURE);
            return new ApplyResult(0, skipped, false, false, false);
        }

        // 5. The mysterious cube at the exact centre. No chest and no loose presses.
        boolean cubePlaced = false;
        if (s.placeCube()) {
            BlockState cube = MeteorsAe2SiteBlocks.cube();
            if (cube != null) {
                w.put(centre, cube, Block.UPDATE_ALL);
                cubePlaced = level.getBlockState(centre).is(cube.getBlock());
            }
        }

        // 6. The shape, one pass over the box. Seal, root and re-skinned seal cells are written at once and never
        // capped, so the room is always sealed; the rest is collected and written inner to outer under the cap.
        MeteorsAe2SiteGeometry.Shape shape = new MeteorsAe2SiteGeometry.Shape(seed, size);
        int reach = MeteorsAe2SiteGeometry.reach(size);
        int dyLo = MeteorsAe2SiteGeometry.minDy();
        int dyHi = MeteorsAe2SiteGeometry.maxDy(size);
        List<int[]> cosmetic = new ArrayList<>();
        List<int[]> budCells = new ArrayList<>();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = dyLo; dy <= dyHi; dy++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    MeteorsAe2SiteGeometry.Layer layer = shape.layer(dx, dy, dz);
                    switch (layer) {
                        case ROOM:
                        case CALCITE:
                            break;
                        case OUTSIDE:
                            if (dy >= 1 && shape.budAbove(dx, dy, dz)) {
                                budCells.add(new int[] {dx, dy, dz, 0});
                            }
                            break;
                        case SEAL:
                        case ROOT:
                            writeLayer(w, pos, cx, cy, cz, dx, dy, dz, layer, seed);
                            break;
                        default:
                            if (MeteorsAe2SiteGeometry.inCoverMask(dx, dy, dz)) {
                                // A re-skinned seal cell (tuff or rind): still part of the cover, so never capped.
                                writeLayer(w, pos, cx, cy, cz, dx, dy, dz, layer, seed);
                            } else {
                                cosmetic.add(new int[] {dx, dy, dz, layer.ordinal()});
                            }
                            break;
                    }
                }
            }
        }

        // 7. Body, under-crust, rind and spikes, inner to outer. This is the only step the change cap can stop. The core
        // above is finished by now, so a failure in this cosmetic step is logged and the result still reports the core.
        try {
            w.startCosmetic();
            cosmetic.sort((a, b) -> Integer.compare(MeteorsAe2SiteGeometry.cheb(a[0], a[1], a[2]),
                    MeteorsAe2SiteGeometry.cheb(b[0], b[1], b[2])));
            MeteorsAe2SiteGeometry.Layer[] layers = MeteorsAe2SiteGeometry.Layer.values();
            for (int[] c : cosmetic) {
                if (w.capped) {
                    break;
                }
                BlockState state = MeteorsAe2SiteBlocks.forLayer(layers[c[3]], MeteorsAe2SiteGeometry.roll(seed, c[0], c[1], c[2]));
                if (state != null) {
                    pos.set(cx + c[0], cy + c[1], cz + c[2]);
                    w.putCapped(pos, state, Block.UPDATE_CLIENTS);
                }
            }

            // 8. Small certus buds on a few crown tops: only on air, and only where a solid block stands below.
            List<BlockState> buds = MeteorsAe2SiteBlocks.buds();
            if (!buds.isEmpty()) {
                BlockState bud = buds.get(0);
                BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
                for (int[] b : budCells) {
                    if (w.capped) {
                        break;
                    }
                    pos.set(cx + b[0], cy + b[1], cz + b[2]);
                    if (!w.loaded(pos.getX(), pos.getZ())) {
                        continue;
                    }
                    BlockState budState = bud;
                    if (!level.getBlockState(pos).isAir()) {
                        // Wet site: a bud may stand in a still water source cell, waterlogged. Nothing else is replaced.
                        if (!wet || !level.getBlockState(pos).is(Blocks.WATER) || !level.getFluidState(pos).isSource()
                                || !level.getFluidState(pos).is(FluidTags.WATER)
                                || !bud.hasProperty(BlockStateProperties.WATERLOGGED)) {
                            continue;
                        }
                        budState = bud.setValue(BlockStateProperties.WATERLOGGED, true);
                    }
                    below.set(pos.getX(), pos.getY() - 1, pos.getZ());
                    if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                        w.putCapped(pos, budState, Block.UPDATE_CLIENTS);
                    }
                }
            }

            // 9. Air margin: every weak block touching the site above the bowl surface goes, so the nodule stands free
            // (the side in the ground is left alone).
            airMargin(level, w, shape, wet, plan.fluidTopY(), centre, s.groundY(), size,
                    plan.paid() ? Integer.MAX_VALUE : MeteorsCompatConfig.ae2VariantMaxChanges() / 4);
        } catch (RuntimeException | LinkageError e) {
            APPLY_LOGGER.warn("[BuildingBridges] AE2 site at {}: the crust step failed; the core stands", centre.toShortString(), e);
        }
        return new ApplyResult(w.changed, w.protectedSkipped, cubePlaced, w.capped, certusStands(level, s));
    }

    /**
     * A weak block: not air, no fluid, hardness 0 to 3, explosion resistance up to 6, no block entity, not protected and
     * not an ore. Soil, sand, gravel, leaves, logs, plain stone and deepslate are weak; ores, obsidian, end stone and
     * chests are not.
     */
    static boolean weak(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty() || isProtected(level, pos, state)) {
            return false;
        }
        float hardness = state.getDestroySpeed(level, pos);
        return hardness >= 0.0F && hardness <= 3.0F && state.getBlock().getExplosionResistance() <= 6.0F
                && !state.is(Tags.Blocks.ORES);
    }

    /** What a cleared cell becomes: air, or the site's fluid on a wet site at or under the fluid top. */
    private static BlockState clearedState(ServerLevel level, boolean wet, int fluidTopY, int y, BlockPos column) {
        if (wet && y <= fluidTopY) {
            BlockPos top = new BlockPos(column.getX(), Math.min(fluidTopY, level.getMaxBuildHeight() - 1), column.getZ());
            if (level.hasChunk(top.getX() >> 4, top.getZ() >> 4) && level.getFluidState(top).isSource()) {
                return level.getFluidState(top).createLegacyBlock();
            }
        }
        return Blocks.AIR.defaultBlockState();
    }

    /** Clears every weak block above the bowl surface, inside the bowl radius, bottom up. Unpaid sites stop at the cap. */
    private static void carveBowl(ServerLevel level, Plan plan, Writer w, boolean wet, BlockPos centre, int g, int size) {
        int rb = MeteorsAe2SiteGeometry.bowlR(size);
        int top = g + MeteorsAe2SiteGeometry.CARVE_UP + MeteorsAe2SiteGeometry.CARVE_ROUGH;
        int cap = plan.paid() ? Integer.MAX_VALUE : MeteorsCompatConfig.ae2VariantMaxChanges() - MeteorsCompatConfig.ae2VariantMaxChanges() / 4;
        int start = w.changed;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos col = new BlockPos.MutableBlockPos();
        int lowest = g - MeteorsAe2SiteGeometry.siteDb(size);
        for (int y = lowest; y <= top; y++) {
            for (int dx = -rb; dx <= rb; dx++) {
                for (int dz = -rb; dz <= rb; dz++) {
                    double d2 = dx * dx + dz * dz;
                    if (d2 > (double) rb * rb) {
                        continue;
                    }
                    double bs = MeteorsAe2SiteGeometry.bowlSurface(g, size, Math.sqrt(d2));
                    if (y <= bs + 1.0E-6) {
                        continue;
                    }
                    if (w.changed - start >= cap) {
                        return;
                    }
                    pos.set(centre.getX() + dx, y, centre.getZ() + dz);
                    if (!w.loaded(pos.getX(), pos.getZ()) || level.isOutsideBuildHeight(y)) {
                        continue;
                    }
                    BlockState old = level.getBlockState(pos);
                    if (weak(level, pos, old)) {
                        col.set(pos.getX(), 0, pos.getZ());
                        w.put(pos, clearedState(level, wet, plan.fluidTopY(), y, col), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }

    /** Clears every weak block next to a site cell that stands above the bowl surface (never the side in the ground). */
    private static void airMargin(ServerLevel level, Writer w, MeteorsAe2SiteGeometry.Shape shape, boolean wet, int fluidTopY,
                                  BlockPos centre, int g, int size, int cap) {
        int start = w.changed;
        int reach = MeteorsAe2SiteGeometry.reach(size) + 1;
        int dyLo = MeteorsAe2SiteGeometry.minDy() - 1;
        int dyHi = MeteorsAe2SiteGeometry.maxDy(size) + 1;
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = dyLo; dy <= dyHi; dy++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (shape.layer(dx, dy, dz) == MeteorsAe2SiteGeometry.Layer.OUTSIDE) {
                        continue;
                    }
                    for (int[] dir : dirs) {
                        int nx = dx + dir[0];
                        int ny = dy + dir[1];
                        int nz = dz + dir[2];
                        if (shape.layer(nx, ny, nz) != MeteorsAe2SiteGeometry.Layer.OUTSIDE) {
                            continue;
                        }
                        int y = centre.getY() + ny;
                        if (y <= MeteorsAe2SiteGeometry.bowlSurface(g, size, Math.sqrt((double) nx * nx + (double) nz * nz))) {
                            continue;
                        }
                        pos.set(centre.getX() + nx, y, centre.getZ() + nz);
                        if (!w.loaded(pos.getX(), pos.getZ()) || level.isOutsideBuildHeight(y) || w.before.containsKey(pos.asLong())) {
                            continue;
                        }
                        if (w.changed - start >= cap) {
                            return;
                        }
                        if (weak(level, pos, level.getBlockState(pos))) {
                            w.put(pos, clearedState(level, wet, fluidTopY, y, pos), Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
    }

    private static final org.slf4j.Logger APPLY_LOGGER = org.slf4j.LoggerFactory.getLogger(MeteorsAe2SitePlacer.class);

    /** Writes one geometry cell with its layer's block (uncapped). */
    private static void writeLayer(Writer w, BlockPos.MutableBlockPos pos, int cx, int cy, int cz, int dx, int dy, int dz,
                                   MeteorsAe2SiteGeometry.Layer layer, long seed) {
        BlockState state = MeteorsAe2SiteBlocks.forLayer(layer, MeteorsAe2SiteGeometry.roll(seed, dx, dy, dz));
        if (state != null) {
            pos.set(cx + dx, cy + dy, cz + dz);
            w.put(pos, state, Block.UPDATE_CLIENTS);
        }
    }

    /**
     * The checks before anything is written: every chunk of the box is loaded and inside the world border, all 125
     * cells of the 5x5x5 around C can be written (inside the build height, not protected), and the landing is sane (no
     * fluid source in the 5x5 footprint from C.y-2 to C.y+3, which turns away ocean, lava and flooded cave landings).
     * Returns ENCLOSURE, LANDING or null.
     *
     * <p>The median-floor test of DESIGN 3.3 is not applied: with the centre formula kept (Q-B2 option A) the blast
     * bowl is not predicted, so the floor height is not known to within the design's two blocks.
     */
    private static Reject checkSite(ServerLevel level, BlockPos centre, MeteorsAe2SiteGeometry.Box box, boolean wet) {
        if (!chunksLoaded(level, box.minX(), box.maxX(), box.minZ(), box.maxZ())) {
            return Reject.ENCLOSURE;
        }
        if (!level.getWorldBorder().isWithinBounds(new BlockPos(box.minX(), centre.getY(), box.minZ()))
                || !level.getWorldBorder().isWithinBounds(new BlockPos(box.maxX(), centre.getY(), box.maxZ()))) {
            return Reject.ENCLOSURE;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (level.isOutsideBuildHeight(pos.getY())) {
                        return Reject.ENCLOSURE;
                    }
                    if (isProtected(level, pos, level.getBlockState(pos))) {
                        return Reject.ENCLOSURE;
                    }
                }
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (!level.isOutsideBuildHeight(pos.getY()) && level.getFluidState(pos).isSource()
                            && !(wet && fluidOpenAbove(level, pos))) {
                        return Reject.LANDING;
                    }
                }
            }
        }
        return null;
    }

    /**
     * Wet sites only: true when the fluid cell at pos belongs to the open fluid above the floor (the column of fluid
     * above it ends in air, a bypass block such as ice, or the build height), as opposed to a fluid pocket buried in
     * rock, which still refuses the landing. Reads only, at most 128 cells up, never loads a chunk.
     */
    private static boolean fluidOpenAbove(ServerLevel level, BlockPos start) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(start.getX(), start.getY(), start.getZ());
        if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) {
            return false;
        }
        for (int i = 0; i < 128; i++) {
            if (level.isOutsideBuildHeight(p.getY())) {
                return true;
            }
            BlockState state = level.getBlockState(p);
            if (state.getFluidState().isEmpty()) {
                return state.isAir() || state.canBeReplaced() || state.is(BYPASSES);
            }
            p.setY(p.getY() + 1);
        }
        return false;
    }

    /**
     * True when the room is sealed as written: all 98 lining cells hold the lining block, the nine floor cells hold a
     * certus floor block (or sky stone without the certus floor) and the room cells hold no fluid. Reads only.
     */
    private static boolean enclosureStands(ServerLevel level, MeteorsAe2SiteSettings s, BlockState calcite, BlockState skyStone) {
        BlockPos c = s.centre();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (MeteorsAe2SiteGeometry.inShell(dx, dy, dz)) {
                        pos.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                        if (!level.getBlockState(pos).is(calcite.getBlock())) {
                            return false;
                        }
                    }
                }
            }
        }
        List<BlockState> choices = MeteorsAe2SiteBlocks.certusFloorChoices();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                pos.set(c.getX() + dx, c.getY() - 1, c.getZ() + dz);
                Block floor = level.getBlockState(pos).getBlock();
                boolean ok = false;
                if (s.certusFloor() && !choices.isEmpty()) {
                    for (BlockState choice : choices) {
                        if (choice.is(floor)) {
                            ok = true;
                            break;
                        }
                    }
                } else {
                    ok = skyStone.is(floor);
                }
                if (!ok) {
                    return false;
                }
                for (int dy = 0; dy <= 1; dy++) {
                    pos.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                    if (!level.getFluidState(pos).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }


    // ------------------------------------------------------------------ paid site receipts (read back from the world)

    /** True when the site centre's chunk is loaded, so the checks below read real blocks. Never loads a chunk. */
    public static boolean siteLoaded(ServerLevel level, BlockPos centre) {
        return level.hasChunk(centre.getX() >> 4, centre.getZ() >> 4);
    }

    /** True when a mysterious cube stands at this exact centre. Reads only. */
    public static boolean cubeStandsAt(ServerLevel level, BlockPos centre) {
        BlockState cube = MeteorsAe2SiteBlocks.cube();
        return cube != null && level.getBlockState(centre).is(cube.getBlock());
    }

    /**
     * The certus floor index for each of the nine floor cells (row-major, dx then dz). The first min(size, 9) cells get
     * a shuffled pass over the tiers so every tier appears (Gate G needs all five); the rest are seeded picks.
     */
    private static int[] floorIndices(RandomSource random, int size) {
        int[] out = new int[9];
        int[] order = new int[9];
        for (int i = 0; i < 9; i++) {
            order[i] = i;
        }
        for (int i = 8; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        for (int i = 0; i < 9; i++) {
            out[order[i]] = i < size ? i : random.nextInt(size);
        }
        return out;
    }

    /** True when all nine floor cells under this centre hold a certus floor block. Reads only. */
    public static boolean certusStandsAt(ServerLevel level, BlockPos centre) {
        List<BlockState> choices = MeteorsAe2SiteBlocks.certusFloorChoices();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                pos.set(centre.getX() + dx, centre.getY() - 1, centre.getZ() + dz);
                Block b = level.getBlockState(pos).getBlock();
                boolean certus = false;
                for (BlockState choice : choices) {
                    if (choice.is(b)) {
                        certus = true;
                        break;
                    }
                }
                if (!certus) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Paid rite repair at a recorded site centre: rewrites the nine floor cells with certus floor blocks (same random
     * stream as apply). Places no cube. Same write rules as apply (protection, loaded chunks). Returns true when a
     * certus floor block stands afterwards.
     */
    public static boolean repairCertusFloorAt(ServerLevel level, BlockPos centre, long seed) {
        List<BlockState> choices = MeteorsAe2SiteBlocks.certusFloorChoices();
        if (choices.isEmpty()) {
            return false;
        }
        Writer w = new Writer(level, MeteorsCompatConfig.ae2VariantMaxChanges(), null);
        RandomSource eggRandom = RandomSource.create(mix(seed, SALT_EGG));
        int[] floorIndex = floorIndices(eggRandom, choices.size());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                pos.set(centre.getX() + dx, centre.getY() - 1, centre.getZ() + dz);
                w.put(pos, choices.get(floorIndex[(dx + 1) * 3 + (dz + 1)]), Block.UPDATE_CLIENTS);
            }
        }
        return certusStandsAt(level, centre);
    }

    /**
     * Paid rite repair of a site's core at its recorded centre, used when the cube is missing there (a crash or a
     * failure part way through apply): the 98-cell calcite lining, the 3x3x2 room, the certus floor and the cube,
     * nothing else, so the same site is finished instead of a second one being started. The lining is re-sealed
     * whatever occupies it, except protected blocks. Same write rules as apply. Returns true when the cube stands.
     */
    public static boolean repairCoreAt(ServerLevel level, BlockPos centre, long seed) {
        BlockState cube = MeteorsAe2SiteBlocks.cube();
        if (cube == null) {
            return false;
        }
        Writer w = new Writer(level, MeteorsCompatConfig.ae2VariantMaxChanges(), null);
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState calcite = MeteorsAe2SiteBlocks.calcite();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        if (calcite != null) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        if (MeteorsAe2SiteGeometry.inShell(dx, dy, dz)) {
                            pos.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                            w.put(pos, calcite, Block.UPDATE_CLIENTS);
                        }
                    }
                }
            }
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                pos.set(centre.getX() + dx, centre.getY(), centre.getZ() + dz);
                w.put(pos, air, Block.UPDATE_CLIENTS);
                pos.set(centre.getX() + dx, centre.getY() + 1, centre.getZ() + dz);
                w.put(pos, air, Block.UPDATE_CLIENTS);
            }
        }
        if (!certusStandsAt(level, centre)) {
            repairCertusFloorAt(level, centre, seed);
        }
        w.put(centre, cube, Block.UPDATE_ALL);
        return cubeStandsAt(level, centre);
    }

    /**
     * The impact point a paid site is planned from for a rite column: one block above the ground under the heightmap
     * top. Null when the chunk is not loaded or there is no ground. Reads only.
     */
    public static BlockPos paidImpactAt(ServerLevel level, BlockPos top) {
        if (!level.hasChunk(top.getX() >> 4, top.getZ() >> 4)) {
            return null;
        }
        int g0 = columnGround(level, top);
        return g0 == NO_GROUND ? null : new BlockPos(top.getX(), g0 + 1, top.getZ());
    }

    /** True when all nine floor cells under the room hold a certus floor block. Reads only. */
    private static boolean certusStands(ServerLevel level, MeteorsAe2SiteSettings s) {
        return s.certusFloor() && certusStandsAt(level, s.centre());
    }

    /**
     * Paid rite repair: rewrites the nine floor cells under the room with certus floor blocks (same random stream as
     * apply) when the site's cube stands but no certus floor block does. Goes through the normal write rules
     * (protection, loaded chunks). Returns true when a certus floor block stands afterwards. Places no cube.
     */
    public static boolean repairCertusFloor(ServerLevel level, Plan plan) {
        List<BlockState> choices = MeteorsAe2SiteBlocks.certusFloorChoices();
        if (choices.isEmpty()) {
            return false;
        }
        MeteorsAe2SiteSettings s = plan.settings();
        Writer w = new Writer(level, MeteorsCompatConfig.ae2VariantMaxChanges(), null);
        RandomSource eggRandom = RandomSource.create(mix(s.seed(), SALT_EGG));
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos c = s.centre();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                pos.set(c.getX() + dx, c.getY() - 1, c.getZ() + dz);
                w.put(pos, choices.get(eggRandom.nextInt(choices.size())), Block.UPDATE_CLIENTS);
            }
        }
        // certusStands asks s.certusFloor(); a forced plan always has it on when the blocks exist.
        return certusStands(level, s);
    }

    // ------------------------------------------------------------------ read-only viability (meteor rites)

    /** How far below the heightmap top a rite column scan looks for ground before giving up. */
    private static final int COLUMN_SCAN_DEPTH = 48;

    /**
     * True when the AE2 blocks a paid rite site needs all exist: sky stone, the mysterious cube and the five certus
     * floor blocks. Registry lookups are cached by MeteorsAe2SiteBlocks; call this from a preflight, not per column.
     */
    public static boolean paidSiteBlocksReady() {
        return MeteorsAe2SiteBlocks.ready(true) && MeteorsAe2SiteBlocks.hasCertusFloor();
    }

    /**
     * Could a sky stone site be built under this column? The shared, read-only form of the checks plan() makes, sized
     * for the tuned meteor: ground below the heightmap top (same bypass rules as the site), no fluid on it, every
     * footprint chunk already loaded, enough build depth, a 5x5x5 core that is not protected, and region permission at the
     * centre and the four rim points. Returns null when viable, otherwise why not.
     *
     * <p>Hot path (Remnant Stars asks once per candidate column): no chunk loads, no logging, no registry lookups and
     * no full plan. The mean-ground and variance refinement of plan() is left out; the impact code keeps its own
     * backstop and diverts when the real plan disagrees.
     *
     * @param top the MOTION_BLOCKING heightmap position of the column (the first free block)
     */
    public static Reject viability(ServerLevel level, BlockPos top, int ommSize) {
        int cx = top.getX();
        int cz = top.getZ();
        if (!level.hasChunk(cx >> 4, cz >> 4)) {
            return Reject.CHUNKS_NOT_LOADED;
        }
        int g0 = columnGround(level, top);
        if (g0 == NO_GROUND) {
            return Reject.NO_GROUND;
        }
        int topY = level.getMaxBuildHeight() - 1;
        if (!UNDERWATER_SITES && !level.getFluidState(new BlockPos(cx, Math.min(g0 + 1, topY), cz)).isEmpty()) {
            return Reject.SUBMERGED;
        }
        float r = radiusForSize(ommSize);
        int ceilR = (int) Math.ceil(r);
        int centerY = MeteorsAe2SiteGeometry.centreY2(g0, ommSize);
        if (centerY - (int) Math.ceil(1.12 * r) < level.getMinBuildHeight() + 2) {
            return Reject.TOO_LOW;
        }
        // The rim probes sit at the bowl radius, the same distance plan() stores; the write box reaches at least as far.
        int bowlRadius = MeteorsAe2SiteGeometry.bowlR(ommSize);
        int reach = MeteorsAe2SiteGeometry.carveReach(ommSize);
        if (!chunksLoaded(level, cx - reach, cx + reach, cz - reach, cz + reach)) {
            return Reject.CHUNKS_NOT_LOADED;
        }
        BlockPos.MutableBlockPos scan = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = -2; dy <= 2; dy++) {
                    scan.set(cx + dx, centerY + dy, cz + dz);
                    if (isProtected(level, scan, level.getBlockState(scan))) {
                        return Reject.PROTECTED_CORE;
                    }
                }
            }
        }
        // The same five probe points the impact checks: centre and the bowl rim along the axes, at the ground.
        if (!MeteorsOmmReflection.regionAllows(level, new BlockPos(cx, g0, cz))
                || !MeteorsOmmReflection.regionAllows(level, new BlockPos(cx + bowlRadius, g0, cz))
                || !MeteorsOmmReflection.regionAllows(level, new BlockPos(cx - bowlRadius, g0, cz))
                || !MeteorsOmmReflection.regionAllows(level, new BlockPos(cx, g0, cz + bowlRadius))
                || !MeteorsOmmReflection.regionAllows(level, new BlockPos(cx, g0, cz - bowlRadius))) {
            return Reject.REGION;
        }
        return null;
    }

    /**
     * The cheap subset used by the plain and Oh No, More Meteors! variant rites: the column's chunk is loaded, there
     * is solid ground below the heightmap top (bypass blocks skipped) and no fluid on it. Reads only.
     */
    public static boolean groundViable(ServerLevel level, BlockPos top) {
        if (!level.hasChunk(top.getX() >> 4, top.getZ() >> 4)) {
            return false;
        }
        int g0 = columnGround(level, top);
        if (g0 == NO_GROUND) {
            return false;
        }
        if (UNDERWATER_SITES) {
            return true;
        }
        int y = Math.min(g0 + 1, level.getMaxBuildHeight() - 1);
        return level.getFluidState(new BlockPos(top.getX(), y, top.getZ())).isEmpty();
    }

    /**
     * Plans a paid (forced minimum) site under a column chosen by a rite sweep. The plan starts one block above the
     * ground under the heightmap top, so the mid-air guard does not reject a column topped by leaves. Then checks the
     * region probes. Reads only. Returns a PlanResult with REGION when a probe is refused.
     */
    public static PlanResult planPaidAt(ServerLevel level, BlockPos top, int ommSize, long seed) {
        if (!level.hasChunk(top.getX() >> 4, top.getZ() >> 4)) {
            return rejected(Reject.CHUNKS_NOT_LOADED);
        }
        BlockPos impact = paidImpactAt(level, top);
        if (impact == null) {
            return rejected(Reject.NO_GROUND);
        }
        return planPaid(level, impact, ommSize, seed);
    }

    /** Plans a paid (forced minimum) site at an impact point and checks the region probes. Reads only. */
    public static PlanResult planPaid(ServerLevel level, BlockPos impact, int ommSize, long seed) {
        PlanResult planned = plan(level, impact, ommSize, seed, true);
        if (planned.plan() == null) {
            return planned;
        }
        for (BlockPos probe : planned.plan().probePoints()) {
            if (!MeteorsOmmReflection.regionAllows(level, probe)) {
                return rejected(Reject.REGION);
            }
        }
        return planned;
    }

    /** Ground under a heightmap top, scanning at most COLUMN_SCAN_DEPTH blocks down. */
    private static int columnGround(ServerLevel level, BlockPos top) {
        int start = Math.min(top.getY(), level.getMaxBuildHeight() - 1);
        int bottom = Math.max(level.getMinBuildHeight(), start - COLUMN_SCAN_DEPTH);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(top.getX(), start, top.getZ());
        for (int y = start; y >= bottom; y--) {
            p.setY(y);
            BlockState state = level.getBlockState(p);
            if (state.isAir() || !state.getFluidState().isEmpty() || state.canBeReplaced() || state.is(BYPASSES)) {
                continue;
            }
            return y;
        }
        return NO_GROUND;
    }

    // ------------------------------------------------------------------ world helpers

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
    static boolean isProtected(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.isAir()) {
            return false;
        }
        return state.is(EXPLOSION_SAFE) || state.is(SITE_PROTECTED) || state.getDestroySpeed(level, pos) < 0.0F
                || state.hasBlockEntity();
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

    /**
     * All block writes go through here: protection, loaded chunks, build height, the geometry box, identical states and
     * the cap. Every cell it changes remembers what was there, so a failed enclosure check can put it all back.
     */
    private static final class Writer {
        private final ServerLevel level;
        private final int cap;
        /** The only area writes may touch; null for the repair paths, which write only inside the 5x5x5 around C. */
        private final MeteorsAe2SiteGeometry.Box box;
        /** Position (packed) to the state it held before this writer first changed it. */
        private final Map<Long, BlockState> before = new HashMap<>();
        int changed;
        int protectedSkipped;
        boolean capped;
        /** Wet site: the soft (cosmetic) writes may also fill fluid source cells. */
        boolean fillFluid;
        /** changed when the cosmetic passes began; the cap counts only writes after it. */
        private int capBase;

        private int lastChunkX = Integer.MIN_VALUE;
        private int lastChunkZ = Integer.MIN_VALUE;
        private boolean lastLoaded;

        Writer(ServerLevel level, int cap, MeteorsAe2SiteGeometry.Box box) {
            this.level = level;
            this.cap = cap;
            this.box = box;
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

        /** Marks the start of the cosmetic passes: the uncapped core writes before it do not count against the cap. */
        void startCosmetic() {
            capBase = changed;
        }

        /** Writes newState unless the cell is outside the box or the world, unloaded, protected or already that state. */
        boolean put(BlockPos pos, BlockState newState, int flags) {
            return write(pos, newState, flags, false);
        }

        /**
         * Like put, but refuses (and sets capped) once the change cap is reached, and never overwrites a fluid source or
         * a block in the buildingbridges:meteor_site_protected tag. Used by the cosmetic passes only.
         */
        boolean putCapped(BlockPos pos, BlockState newState, int flags) {
            if (changed - capBase >= cap) {
                capped = true;
                return false;
            }
            return write(pos, newState, flags, true);
        }

        private boolean write(BlockPos pos, BlockState newState, int flags, boolean soft) {
            if (box != null && !box.contains(pos)) {
                return false;
            }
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
            if (soft && ((old.getFluidState().isSource() && !fillFluid) || old.is(SITE_PROTECTED))) {
                return false;
            }
            // An immutable copy: some block hooks keep the position they are given.
            BlockPos at = pos.immutable();
            if (!level.setBlock(at, newState, flags)) {
                return false;
            }
            before.putIfAbsent(at.asLong(), old);
            changed++;
            return true;
        }

        /** Puts every cell this writer changed back to what it held, and forgets the count. */
        void rollback() {
            for (Map.Entry<Long, BlockState> e : before.entrySet()) {
                level.setBlock(BlockPos.of(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS);
            }
            before.clear();
            changed = 0;
            capBase = 0;
        }
    }
}
