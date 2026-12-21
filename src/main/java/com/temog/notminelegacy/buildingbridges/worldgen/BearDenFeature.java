package com.temog.notminelegacy.buildingbridges.worldgen;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds a near-surface natural cave, carves its entrance open to the minimum bear-accessible
 * size (4 wide × 5 tall), decorates the interior, and spawns the resident bears.
 *
 * <h3>Spawn hierarchy</h3>
 * Called from two places:
 * <ol>
 *   <li><b>Worldgen</b> — placed by the biome modifier, calls {@link #tryFindAndPlaceDen} with
 *       the feature origin as the search centre.
 *   <li><b>Bear spawn</b> — {@code NaturalistBearTamingMixin.aiStep} calls
 *       {@link #tryFindAndPlaceDen} on the bear's first tick:
 *       <ol>
 *         <li>Biome in {@code DEN_SPAWN_BIOMES}? No → bear anchors home to spawn pos (denless roamer).
 *         <li>Cave found nearby? Yes → carve + decorate + spawn family, assign as home.
 *         <li>No cave: {@link BearConfig#DEN_NO_CAVE_SPAWN_PERCENT}% → denless roamer, else discard.
 *       </ol>
 * </ol>
 *
 * <h3>Cave acceptance</h3>
 * Any near-surface roofed-air pocket that fits within the configured span limits and has at
 * least one horizontal connection to the outside is a candidate. The entrance is then
 * <em>carved</em> to the minimum size — natural cave openings no longer need to be pre-sized.
 *
 * <h3>Performance</h3>
 * Pure block-access (no per-tick cost). The flood is hard-capped; most attempts abort at the
 * heightmap scan or the first few BFS cells.
 */
public class BearDenFeature extends Feature<NoneFeatureConfiguration> {

    // --- Lazy block palette (resolved after all registries are populated) ---
    private static volatile boolean paletteReady = false;
    private static BlockState wallMossy;   // regions_unexplored:mossy_stone / mossy_cobblestone
    private static BlockState logOak;      // quark:hollow_oak_log      / oak_log
    private static BlockState logSpruce;   // quark:hollow_spruce_log   / spruce_log
    private static BlockState logDarkOak;  // quark:hollow_dark_oak_log / dark_oak_log

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation BEAR_TYPE_ID = new ResourceLocation("naturalist", "bear");

    private static final int SET = 3; // standard setBlock flag

    /** Radius (blocks) the seed scan checks around the surface origin. */
    private static final int SEED_RADIUS = 6;
    /** How many blocks below surface the seed scan descends. */
    private static final int SEED_DOWN   = 8;
    /** Solid-block-above distance that classifies an air cell as "inside terrain, not sky". */
    private static final int ROOF_SCAN   = 6;
    /** BFS cap — caves larger than this are cave systems, not dens. */
    private static final int FLOOD_CAP   = 320;
    /** Hard cap on cobwebs placed per den, regardless of size or cobwebPercent. */
    private static final int MAX_COBWEBS_PER_DEN = 3;
    /** Minimum width of the carved entrance opening. */
    private static final int ENT_WIDTH   = 4;
    /** Minimum height of the carved entrance opening. */
    private static final int ENT_HEIGHT  = 5;
    /** Interior free-air height kept for adult bear movement and spawning. */
    private static final int BEAR_CLEAR_HEIGHT = 5;
    /** Max blocks the entry corridor is carved outward before giving up on reaching sky. */
    private static final int MAX_CORRIDOR = 10;

    public BearDenFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    // ── Lazy palette ─────────────────────────────────────────────────────────

    private static void ensurePalette() {
        if (paletteReady) return;
        wallMossy  = blockOr("regions_unexplored", "mossy_stone",      Blocks.MOSSY_COBBLESTONE.defaultBlockState());
        logOak     = blockOr("quark", "hollow_oak_log",                Blocks.OAK_LOG.defaultBlockState());
        logSpruce  = blockOr("quark", "hollow_spruce_log",             Blocks.SPRUCE_LOG.defaultBlockState());
        logDarkOak = blockOr("quark", "hollow_dark_oak_log",           Blocks.DARK_OAK_LOG.defaultBlockState());
        paletteReady = true;
    }

    private static BlockState blockOr(String mod, String path, BlockState fallback) {
        Block b = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(mod, path));
        return (b != null && b != Blocks.AIR) ? b.defaultBlockState() : fallback;
    }

    // ── Feature entry point ───────────────────────────────────────────────────

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        // Bear bridge master switch, read at generation time. Dens already generated stay.
        if (!BearConfig.bridgeEnabled()) return false;
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        // Gate worldgen on the SAME biome config the runtime spawn path uses, so denSpawnBiomes is
        // the single source of truth for both. The biome-modifier tag only needs to be a superset.
        if (!isDenBiome(level, origin)) return false;

        // denRarity is a probability (0.0–1.0) that this eligible chunk even attempts a den.
        // One attempt per chunk — rarity controls how many chunks try, not how many dens appear.
        double rarity = BearConfig.DEN_RARITY.get();
        RandomSource random = ctx.random();
        if (rarity <= 0.0 || random.nextDouble() >= rarity) return false;

        int chunkX = origin.getX() & ~15;
        int chunkZ = origin.getZ() & ~15;
        int x = chunkX + random.nextInt(16);
        int z = chunkZ + random.nextInt(16);
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
        // Worldgen: no triggering bear, so a placed den spawns a full family (0 already present).
        return placeDenAt(level, new BlockPos(x, y, z), random, 0) != null;
    }

    /**
     * True if {@code pos}'s biome is in the {@link BearConfig#DEN_SPAWN_BIOMES} list — the single
     * source of truth for both worldgen placement and the runtime bear-spawn hierarchy. Accepts
     * biome IDs ({@code namespace:path}) and biome tags ({@code #namespace:tag}).
     */
    public static boolean isDenBiome(LevelAccessor level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        for (String entry : BearConfig.DEN_SPAWN_BIOMES.get()) {
            try {
                if (entry.startsWith("#")) {
                    if (biome.is(TagKey.create(Registries.BIOME, new ResourceLocation(entry.substring(1))))) return true;
                } else if (biome.is(ResourceKey.create(Registries.BIOME, new ResourceLocation(entry)))) {
                    return true;
                }
            } catch (Exception ignored) {
                // Malformed entry — skip it.
            }
        }
        return false;
    }

    /**
     * Finds a qualifying cave within the configured search radius, carves its entrance, decorates
     * it, and spawns the resident bears. Returns the buried marker {@link BlockPos}, or {@code null}
     * if no suitable cave was found.
     *
     * <p>{@code existingAdults} is the number of adult bears already accounted for at the den
     * (1 from the bear-spawn path whose own bear becomes a resident; 0 from worldgen) so the
     * cluster adult cap is not exceeded.
     *
     * <p>Accepts both {@link WorldGenLevel} (worldgen) and {@link ServerLevel} (spawn path) —
     * both implement {@link LevelAccessor}. The runtime path skips unloaded chunks and may use a
     * wider radius; the worldgen path stays near the origin to remain inside writable bounds.
     */
    public static BlockPos tryFindAndPlaceDen(LevelAccessor level, BlockPos centre,
                                              RandomSource random, int existingAdults) {
        if (!BearConfig.bridgeEnabled()) return null;
        ensurePalette();
        boolean runtime = level instanceof ServerLevel;
        // Worldgen does ONLY the origin attempt — wider offsets risk carving outside the writable
        // region. The per-column seed scan already covers the chunk. Runtime (live level) is safe
        // to search a wide radius.
        int maxR     = runtime ? BearConfig.DEN_SEARCH_CHUNKS.get() * 16 : 0;
        int attempts = runtime ? 24 : 0;

        // Quick attempt at the centre itself before scanning further.
        BlockPos marker = placeDenAt(level, centre, random, existingAdults);
        if (marker != null) return marker;

        for (int i = 0; i < attempts; i++) {
            int x = centre.getX() + random.nextInt(maxR * 2 + 1) - maxR;
            int z = centre.getZ() + random.nextInt(maxR * 2 + 1) - maxR;
            // Never force a chunk load at runtime — only search already-loaded terrain.
            if (runtime && ((ServerLevel) level).getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
            if (y <= level.getMinBuildHeight() + 1) continue;
            marker = placeDenAt(level, new BlockPos(x, y, z), random, existingAdults);
            if (marker != null) return marker;
        }
        return null;
    }

    /** Try to find and decorate a den starting from exactly this surface origin. */
    private static BlockPos placeDenAt(LevelAccessor level, BlockPos origin,
                                       RandomSource random, int existingAdults) {
        ensurePalette(); // every entry path must guarantee the block palette is resolved
        try {
            BlockPos seed = findCaveSeed(level, origin);
            if (seed == null) return null;

            Cave cave = floodCave(level, seed);
            if (cave == null) return null;
            // Worldgen-only: vanilla's WorldGenRegion logs (and may drop) setBlock calls too far
            // from the chunk currently being decorated ("Detected setBlock in a far chunk"). The
            // corridor carve can reach MAX_CORRIDOR + ENT_WIDTH blocks beyond the cave's own
            // bounding box, which combined with a wide DEN_MAX_HSPAN can cross that boundary.
            // The runtime bear-spawn path uses a live ServerLevel with no such restriction.
            if (!(level instanceof ServerLevel) && !isWithinSafeWriteRadius(origin, cave)) return null;
            if (hasUnsafeFluidOrHazard(level, cave)) return null;

            // Carve the entrance to the minimum passable size and get the walkable floor cells.
            List<BlockPos> entrances = carveEntrance(level, cave);
            if (entrances.isEmpty()) return null;
            clearInteriorHeadroom(level, cave);

            BlockPos marker = decorate(level, cave, origin, entrances, random);
            spawnResidents(level, cave, entrances, origin, marker, random, existingAdults);
            LOGGER.info("[BuildingBridges] Bear den placed at {}, {}, {} ({})",
                    marker.getX(), marker.getY(), marker.getZ(),
                    (level instanceof ServerLevel) ? "runtime spawn" : "worldgen");
            return marker;
        } catch (Exception ex) {
            // A den feature must NEVER crash chunk generation — that freezes world creation.
            // Degrade gracefully: log and skip this den.
            LOGGER.error("[BuildingBridges] Bear den placement failed at {} — skipped to protect worldgen", origin, ex);
            return null;
        }
    }

    // ── Cave detection ────────────────────────────────────────────────────────

    /**
     * Scan columns around the centre for the first roofed-air-with-floor cell. The scan window
     * is anchored to <em>each column's own surface</em> (not the centre's Y), so a cave that opens
     * partway down a hillside is found even when the centre sits on the hilltop above it.
     */
    private static BlockPos findCaveSeed(LevelAccessor level, BlockPos centre) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -SEED_RADIUS; dx <= SEED_RADIUS; dx++) {
            for (int dz = -SEED_RADIUS; dz <= SEED_RADIUS; dz++) {
                int sx = centre.getX() + dx, sz = centre.getZ() + dz;
                int surfY = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, sx, sz);
                // Every cell below this column's surface is roofed by definition — no scan needed.
                for (int y = surfY - 1; y >= surfY - 1 - SEED_DOWN; y--) {
                    m.set(sx, y, sz);
                    if (!level.getBlockState(m).isAir()) continue;
                    // Needs a floor to stand on.
                    if (isSolid(level, m.below()) || isSolid(level, m.below(2))) return m.immutable();
                }
            }
        }
        return null;
    }

    /**
     * BFS-flood roofed air from the seed. Returns the cave if it fits within the configured
     * span limits and has at least one horizontal opening to the outside.
     *
     * <p>Entrance <em>size</em> is deliberately NOT checked here — {@link #carveEntrance}
     * opens small gaps up to the required minimum. Only span (no sprawling systems) and
     * minimum volume (not a tiny crack) are validated.
     */
    private static Cave floodCave(LevelAccessor level, BlockPos seed) {
        final int maxH   = BearConfig.DEN_MAX_HSPAN.get();
        final int maxV   = BearConfig.DEN_MAX_VSPAN.get();
        final int minVol = BearConfig.DEN_MIN_VOLUME.get();

        Set<Long>      seen       = new HashSet<>();
        Set<Long>      faceSeen   = new HashSet<>();
        List<BlockPos> cells      = new ArrayList<>();
        List<BlockPos> faceAir    = new ArrayList<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(seed);
        seen.add(seed.asLong());

        int minX = seed.getX(), maxX = minX;
        int minY = seed.getY(), maxY = minY;
        int minZ = seed.getZ(), maxZ = minZ;

        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            cells.add(p);
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
            if (maxX - minX > maxH || maxZ - minZ > maxH || maxY - minY > maxV) return null;

            for (Direction dir : Direction.values()) {
                BlockPos n = p.relative(dir);
                if (!level.getBlockState(n).isAir()) continue;
                if (!isRoofed(level, n)) {
                    // n is open sky — p is the boundary cave cell (the entrance face).
                    // Only horizontal openings qualify as doorways.
                    if (dir.getAxis().isHorizontal() && faceSeen.add(p.asLong())) faceAir.add(p.immutable());
                    continue;
                }
                if (!seen.add(n.asLong())) continue;
                if (seen.size() > FLOOD_CAP) return null; // sprawling system → reject
                queue.add(n.immutable());
            }
        }

        if (cells.size() < minVol || faceAir.isEmpty()) return null;
        return new Cave(cells, faceAir, minX, maxX, minY, maxY, minZ, maxZ);
    }

    /**
     * Rejects caves whose eventual writes (corridor carve, interior headroom, wall decoration)
     * could reach outside a safe radius of the feature's origin chunk. Conservative box: the
     * origin chunk plus one full chunk of buffer in every direction, minus the corridor +
     * entrance-width + wall-touch margin the later carving/decoration passes need. Called before
     * any block is written, so a rejected cave leaves no trace (same abort-cleanly pattern as
     * every other candidate check in this class).
     */
    private static boolean isWithinSafeWriteRadius(BlockPos origin, Cave cave) {
        int margin = MAX_CORRIDOR + ENT_WIDTH + 2;
        int chunkMinX = (origin.getX() & ~15) - 16;
        int chunkMaxX = (origin.getX() & ~15) + 31;
        int chunkMinZ = (origin.getZ() & ~15) - 16;
        int chunkMaxZ = (origin.getZ() & ~15) + 31;
        return cave.minX - margin >= chunkMinX && cave.maxX + margin <= chunkMaxX
            && cave.minZ - margin >= chunkMinZ && cave.maxZ + margin <= chunkMaxZ;
    }

    // ── Entrance carving ──────────────────────────────────────────────────────

    /**
     * Carves a guaranteed walkable {@value #ENT_WIDTH}-wide × {@value #ENT_HEIGHT}-tall corridor
     * from inside the chamber straight out through the hill until it breaks to open sky, laying a
     * solid floor the whole way. This is what gives every den a real entry/exit — a fixed-depth
     * carve could stop short of the hill face and trap the bears inside.
     *
     * @return the walkable floor cells along the corridor (used for spawning + as exit anchors).
     */
    private static List<BlockPos> carveEntrance(LevelAccessor level, Cave cave) {
        List<BlockPos> faceAir = cave.faceAir;
        if (faceAir.isEmpty()) return List.of();

        // Dominant opening direction: where most face cells touch open (non-roofed) sky.
        Direction openDir = Direction.NORTH;
        int best = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            int cnt = 0;
            for (BlockPos p : faceAir) {
                BlockPos n = p.relative(dir);
                if (level.getBlockState(n).isAir() && !isRoofed(level, n)) cnt++;
            }
            if (cnt > best) { best = cnt; openDir = dir; }
        }
        Direction perp = openDir.getClockWise();

        // Floor level of the doorway: the lowest face cell that has a solid block to stand on
        // (so the corridor follows the chamber floor, not a crack at the very bottom).
        int floorY = Integer.MAX_VALUE;
        for (BlockPos p : faceAir) {
            if (isSolid(level, p.below()) && p.getY() < floorY) floorY = p.getY();
        }
        if (floorY == Integer.MAX_VALUE) {
            for (BlockPos p : faceAir) floorY = Math.min(floorY, p.getY());
        }

        // Centre of the opening at that floor level.
        long sx = 0, sz = 0;
        for (BlockPos p : faceAir) { sx += p.getX(); sz += p.getZ(); }
        BlockPos doorway = new BlockPos((int) (sx / faceAir.size()), floorY, (int) (sz / faceAir.size()));

        BlockState floorFill = denFloorFill(level, cave);
        int halfW = ENT_WIDTH / 2;

        // Plan outward from 2 blocks inside the chamber until a column breaks to open sky.
        // Validate the whole route before carving, so a bad route does not leave half-cut caves.
        List<BlockPos> columns = new ArrayList<>();
        boolean reachedSky = false;
        for (int d = -2; d <= MAX_CORRIDOR && !reachedSky; d++) {
            BlockPos col = doorway.relative(openDir, d);
            // Detect "outside" from the ORIGINAL terrain above this column, before carving it.
            boolean openHere = d >= 0 && !isRoofed(level, col.above(1));
            columns.add(col.immutable());
            if (openHere) reachedSky = true;
        }
        if (!reachedSky) return List.of();

        for (BlockPos col : columns) {
            for (int w = -halfW; w < ENT_WIDTH - halfW; w++) {
                BlockPos base = col.relative(perp, w);
                if (isUnsafe(level, base.below())) return List.of();
                for (int h = 0; h < ENT_HEIGHT; h++) {
                    if (!canClearToAir(level, base.above(h))) return List.of();
                }
            }
        }

        List<BlockPos> entrances = new ArrayList<>();
        for (BlockPos col : columns) {
            for (int w = -halfW; w < ENT_WIDTH - halfW; w++) {
                BlockPos base = col.relative(perp, w);
                // Guarantee a floor so the bear can walk the corridor.
                if (!isSolid(level, base.below())) level.setBlock(base.below(), floorFill, SET);
                // Clear the ENT_HEIGHT-tall passage.
                for (int h = 0; h < ENT_HEIGHT; h++) carveAir(level, base.above(h));
                entrances.add(base.immutable());
            }
        }
        return entrances;
    }

    /** Removes a single carvable block (leaves bedrock / logs / leaves / fluids untouched). */
    private static void carveAir(LevelAccessor level, BlockPos pos) {
        BlockState bs = level.getBlockState(pos);
        if (!bs.isAir()
                && bs.getFluidState().isEmpty()
                && !bs.is(Blocks.BEDROCK)
                && !bs.is(BlockTags.LOGS)
                && !bs.is(BlockTags.LEAVES)) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), SET);
        }
    }

    /** A solid block to patch floor gaps with — sampled from the cave's existing floor to blend. */
    private static BlockState denFloorFill(LevelAccessor level, Cave cave) {
        for (BlockPos p : cave.cells) {
            BlockState below = level.getBlockState(p.below());
            if (below.isSolid() && !below.is(BlockTags.LEAVES)) return below;
        }
        return Blocks.COARSE_DIRT.defaultBlockState();
    }

    /**
     * Opens the den's walkable cells to the same 5-block clearance as the entrance. This keeps
     * residents from spawning under low natural cave lips where an adult hitbox can wedge.
     */
    private static void clearInteriorHeadroom(LevelAccessor level, Cave cave) {
        for (BlockPos air : cave.cells) {
            if (!isSolid(level, air.below())) continue;
            boolean clearable = true;
            for (int h = 0; h < BEAR_CLEAR_HEIGHT; h++) {
                if (!canClearToAir(level, air.above(h))) {
                    clearable = false;
                    break;
                }
            }
            if (!clearable) continue;
            for (int h = 0; h < BEAR_CLEAR_HEIGHT; h++) carveAir(level, air.above(h));
        }
    }

    /** Rejects flooded, lava-adjacent, or fire/magma-adjacent pockets before any carving happens. */
    private static boolean hasUnsafeFluidOrHazard(LevelAccessor level, Cave cave) {
        for (BlockPos air : cave.cells) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= BEAR_CLEAR_HEIGHT; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (isUnsafe(level, air.offset(dx, dy, dz))) return true;
                    }
                }
            }
        }
        return false;
    }

    // ── Decoration ────────────────────────────────────────────────────────────

    private static BlockPos decorate(LevelAccessor level, Cave cave, BlockPos origin,
                                      List<BlockPos> entrances, RandomSource random) {
        int cobwebPct = BearConfig.DEN_COBWEB_PERCENT.get();
        int mossPct   = BearConfig.DEN_MOSS_PERCENT.get();

        // Sparse cobwebs under solid ceilings in the cave interior — hard-capped so even a large
        // den stays cobweb-light.
        if (cobwebPct > 0) {
            int placed = 0;
            for (BlockPos air : cave.cells) {
                if (placed >= MAX_COBWEBS_PER_DEN) break;
                if (isSolid(level, air.above()) && level.getBlockState(air).isAir()
                        && random.nextInt(100) < cobwebPct) {
                    level.setBlock(air, Blocks.COBWEB.defaultBlockState(), SET);
                    placed++;
                }
            }
        }

        // Mossy stone on stone wall blocks bordering the cave (each wall block rolls once).
        if (mossPct > 0) {
            Set<Long> walls = new HashSet<>();
            for (BlockPos air : cave.cells) {
                for (Direction dir : Direction.values()) {
                    BlockPos nb = air.relative(dir);
                    if (level.getBlockState(nb).is(BlockTags.BASE_STONE_OVERWORLD)) walls.add(nb.asLong());
                }
            }
            for (long key : walls) {
                if (random.nextInt(100) < mossPct) level.setBlock(BlockPos.of(key), wallMossy, SET);
            }
        }

        // Single floor pass: find the log cell (nearest non-entrance floor) and marker cell (deepest).
        Set<Long> entranceKeys = new HashSet<>();
        for (BlockPos e : entrances) entranceKeys.add(e.asLong());

        BlockPos logFloor = null, backFloor = null;
        double nearNonEnt = Double.MAX_VALUE, far = -1;
        for (BlockPos air : cave.cells) {
            if (!isSolid(level, air.below())) continue;
            double d = origin.distSqr(air);
            if (d > far) { far = d; backFloor = air; }
            if (!entranceKeys.contains(air.asLong()) && d < nearNonEnt) { nearNonEnt = d; logFloor = air; }
        }

        // Fallen hollow log just inside the entrance (never at the doorway itself).
        if (logFloor != null
                && random.nextInt(100) < BearConfig.DEN_HOLLOW_LOG_PERCENT.get()
                && level.getBlockState(logFloor).isAir()) {
            Direction.Axis axis = (cave.maxX - cave.minX) >= (cave.maxZ - cave.minZ)
                    ? Direction.Axis.Z : Direction.Axis.X;
            level.setBlock(logFloor, withAxis(pickLog(level, origin), axis), SET);
        }

        // Marker buried under the deepest floor cell.
        BlockPos marker = (backFloor != null ? backFloor : cave.cells.get(0)).below();
        level.setBlock(marker, BuildingBridgesBlocks.BEAR_DEN_MARKER.get().defaultBlockState(), SET);
        return marker;
    }

    // ── Resident spawning ─────────────────────────────────────────────────────

    private static volatile EntityType<?> cachedBearType;
    private static volatile boolean bearTypeResolved;

    private static EntityType<?> bearType() {
        if (!bearTypeResolved) {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            cachedBearType = ForgeRegistries.ENTITY_TYPES.containsKey(BEAR_TYPE_ID)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(BEAR_TYPE_ID) : null;
            bearTypeResolved = true;
        }
        return cachedBearType;
    }

    private static void spawnResidents(LevelAccessor level, Cave cave, List<BlockPos> entrances,
                                       BlockPos origin, BlockPos marker, RandomSource random,
                                       int existingAdults) {
        if (!BearConfig.DEN_SPAWN_RESIDENTS.get()) return;
        EntityType<?> type = bearType();
        if (type == null) return; // Naturalist not loaded

        // Get a concrete ServerLevel for entity creation.
        ServerLevel server;
        if      (level instanceof ServerLevel sl)    server = sl;
        else if (level instanceof WorldGenLevel wgl) server = wgl.getLevel();
        else return;

        // Prefer confirmed entrance cells with full adult-bear clearance. Fall back to any
        // interior cell with the same headroom if the entrance cells are all occupied.
        List<BlockPos> floors = new ArrayList<>(entrances);
        floors.removeIf(p -> !isBearWalkableFloor(level, p));
        if (floors.isEmpty()) {
            for (BlockPos air : cave.cells) {
                if (isBearWalkableFloor(level, air)) floors.add(air);
            }
        }
        if (floors.isEmpty()) return;
        floors.sort((a, b) -> Double.compare(origin.distSqr(a), origin.distSqr(b)));

        int slot        = 0;
        int maxAdults   = BearConfig.DEN_MAX_ADULTS.get();
        int adultChance = Math.max(1, BearConfig.DEN_SECOND_ADULT_CHANCE.get());

        // Adults: the triggering bear (existingAdults) already counts. Spawn the first guaranteed
        // adult only when none is present, then roll for each one up to the cap.
        int adults = existingAdults;
        if (adults == 0) {
            spawnBear(level, server, type, floors.get(slot++ % floors.size()), marker, false, random);
            adults = 1;
        }
        for (; adults < maxAdults; adults++) {
            if (random.nextInt(adultChance) != 0) break;
            spawnBear(level, server, type, floors.get(slot++ % floors.size()), marker, false, random);
        }

        int maxCubs = BearConfig.DEN_MAX_CUBS.get();
        int cubPct  = BearConfig.DEN_CUB_CHANCE.get();
        // First cub is always guaranteed (min 1). Additional cubs up to maxCubs roll cubChancePercent.
        if (maxCubs > 0) {
            spawnBear(level, server, type, floors.get(slot++ % floors.size()), marker, true, random);
        }
        for (int c = 1; c < maxCubs; c++) {
            if (random.nextInt(100) < cubPct)
                spawnBear(level, server, type, floors.get(slot++ % floors.size()), marker, true, random);
        }
    }

    private static void spawnBear(LevelAccessor level, ServerLevel server, EntityType<?> type,
                                   BlockPos pos, BlockPos marker, boolean baby, RandomSource random) {
        try {
            Entity e = type.create(server);
            if (!(e instanceof Mob mob)) return;
            mob.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
            if (baby && mob instanceof AgeableMob age) age.setBaby(true);
            // Set denPos before addFreshEntity so it serialises into the chunk immediately.
            // finalizeSpawn is NOT called here, so the taming mixin's den-scan never fires.
            if (mob instanceof IBearTameCompanion tame) tame.buildingbridges$setDenPos(marker);
            level.addFreshEntity(mob);
        } catch (Exception ex) {
            LOGGER.warn("[BuildingBridges] Failed to spawn bear den resident at {}", pos, ex);
        }
    }

    // ── Block helpers ─────────────────────────────────────────────────────────

    private static boolean isSolid(LevelAccessor level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.isSolid() && !s.is(BlockTags.LEAVES);
    }

    private static boolean isBearWalkableFloor(LevelAccessor level, BlockPos pos) {
        if (!isSolid(level, pos.below()) || isUnsafe(level, pos.below())) return false;
        for (int h = 0; h < BEAR_CLEAR_HEIGHT; h++) {
            if (!level.getBlockState(pos.above(h)).isAir()) return false;
        }
        return true;
    }

    private static boolean canClearToAir(LevelAccessor level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.isAir()
                || (state.getFluidState().isEmpty()
                && !state.is(Blocks.BEDROCK)
                && !state.is(BlockTags.LOGS)
                && !state.is(BlockTags.LEAVES)
                && !isUnsafeState(state));
    }

    private static boolean isUnsafe(LevelAccessor level, BlockPos pos) {
        return isUnsafeState(level.getBlockState(pos));
    }

    private static boolean isUnsafeState(BlockState state) {
        return !state.getFluidState().isEmpty()
                || state.is(Blocks.LAVA)
                || state.is(Blocks.FIRE)
                || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK);
    }

    private static boolean isRoofed(LevelAccessor level, BlockPos pos) {
        for (int i = 1; i <= ROOF_SCAN; i++) {
            if (isSolid(level, pos.above(i))) return true;
        }
        return false;
    }

    private static BlockState pickLog(LevelAccessor level, BlockPos pos) {
        var biome = level.getBiome(pos);
        if (biome.is(BiomeTags.IS_TAIGA)) return logSpruce;
        if (biome.is(BiomeTags.IS_FOREST) && biome.value().getBaseTemperature() < 0.4f) return logDarkOak;
        return logOak;
    }

    private static BlockState withAxis(BlockState state, Direction.Axis axis) {
        if (state.hasProperty(BlockStateProperties.AXIS)) return state.setValue(BlockStateProperties.AXIS, axis);
        if (state.getBlock() instanceof RotatedPillarBlock) return state.setValue(RotatedPillarBlock.AXIS, axis);
        return state;
    }

    // ── Cave record ───────────────────────────────────────────────────────────

    private static final class Cave {
        final List<BlockPos> cells;
        /** Cave air cells that horizontally touch open sky — the raw entrance-face boundary. */
        final List<BlockPos> faceAir;
        final int minX, maxX, minY, maxY, minZ, maxZ;

        Cave(List<BlockPos> cells, List<BlockPos> faceAir,
             int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
            this.cells   = cells;
            this.faceAir = faceAir;
            this.minX = minX; this.maxX = maxX;
            this.minY = minY; this.maxY = maxY;
            this.minZ = minZ; this.maxZ = maxZ;
        }
    }
}
