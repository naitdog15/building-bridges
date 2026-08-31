package com.temog.notminelegacy.buildingbridges.compat.lso.scan;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoBridgeConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

import sfiomn.legendarysurvivaloverhaul.api.data.json.JsonTemperatureBlock;
import sfiomn.legendarysurvivaloverhaul.api.data.manager.TemperatureDataManager;
import sfiomn.legendarysurvivaloverhaul.common.temperature.BlockModifier;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.util.MathUtil;
import sfiomn.legendarysurvivaloverhaul.util.SpreadPoint;

/**
 * Replacement implementation of LSO's {@code BlockModifier#getWorldInfluence} block-influence BFS
 * — the hottest code path in the pack's survival stack (it runs per player, per temperature tick,
 * and walks up to a few thousand block positions).
 *
 * <p>Called from {@code LsoBlockModifierMixin}'s cancellable HEAD inject, which is gated on LSO
 * being present at the exact supported version. Written as one readable class rather than a set of
 * bytecode-local injections so it can be diffed against the Legendary Survival Lite fork's own
 * {@code BlockModifier} (the other vehicle for this work) line by line.
 *
 * <p><b>Output is identical to upstream</b> for every reachable input. Three layers of work:
 *
 * <ol>
 *   <li><b>Fork baseline</b> (always on, no config key — it changes cost, not results): FIFO
 *       {@link ArrayDeque} instead of {@code ArrayList.remove(0)}'s O(n²) shift; the
 *       {@code hasCeiling}/{@code canSeeSky} pair hoisted out of the per-node loop; a per-call
 *       accumulator instead of four mutable fields on the shared registry-singleton modifier
 *       (client and server threads both call this in single player); a defensive 20,000-node
 *       backstop; reuse of the {@code BlockState} the spread point already captured; and the
 *       air early-out moved ahead of registry-key resolution.</li>
 *   <li><b>Persistent block data cache</b> ({@code performance.blockScanCache}): identity-keyed
 *       {@code Block -> data}, so {@code ForgeRegistries.BLOCKS.getKey} runs once per distinct
 *       block for the session rather than once per visited node. Invalidated whenever LSO's
 *       temperature block data is (re)applied — see {@link #onTemperatureBlockDataChanged}.</li>
 *   <li><b>Section-level pre-rejection</b> ({@code performance.blockScanPreReject}): the
 *       bridge-only win. Before walking anything, the chunk sections intersecting the scan's
 *       bounding box are asked — via their palettes — whether they could possibly hold a
 *       temperature-bearing block. If none can, the answer is 0.0f without a BFS at all, which is
 *       the overwhelmingly common case (a player nowhere near a heat or cold source).</li>
 * </ol>
 *
 * <p>The rejector is deliberately asymmetric: a false positive only costs a BFS that would have
 * run anyway, while a false negative would silently drop real temperature. Anything unknown —
 * data never observed, chunk not loaded, absurd scan radius — runs the scan.
 */
public final class LsoBlockScanEngine {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Defensive backstop only; a spatial spread budget normally keeps visited nodes far below this. */
    private static final int MAX_VISITED_NODES = 20000;

    /** Beyond this the section sweep would cost more than the BFS it is trying to avoid. */
    private static final int MAX_PRE_REJECT_RADIUS = 128;

    /** Safety factor on the pre-rejection radius — see {@link #scanRadius(int)}. */
    private static final double STEP_DISPLACEMENT_BOUND = 3.0;

    /** {@code Direction.values()} clones its array on every call, and the BFS calls it per node. */
    private static final Direction[] DIRECTIONS = Direction.values();

    /** Stand-in for "this block has no temperature data"; behaves as upstream's null does. */
    private static final List<JsonTemperatureBlock> NO_DATA = List.of();

    /**
     * {@link Block} does not override {@code equals}/{@code hashCode}, so a {@link ConcurrentHashMap}
     * keyed by it IS an identity map — with the thread safety an {@link IdentityHashMap} could not
     * give us here (single player runs this from the client and server threads at once).
     *
     * <p>Invalidation REPLACES this map rather than clearing it, so a scan already in flight when
     * a reload lands writes its pre-reload lookups into a map nothing will read again, instead of
     * re-poisoning the live one after the clear.
     */
    private static volatile ConcurrentHashMap<Block, List<JsonTemperatureBlock>> blockData = new ConcurrentHashMap<>();

    /** Registry names LSO currently has block temperature data for; null until data is first observed. */
    private static volatile Set<ResourceLocation> dataKeys;

    /** Resolved form of {@link #dataKeys}; null when it needs rebuilding. */
    private static volatile Set<Block> temperatureBearingBlocks;

    private static Boolean cacheEnabled;
    private static Boolean preRejectEnabled;

    private LsoBlockScanEngine() {}

    /**
     * Invalidates every cached view of LSO's block temperature data. Called from
     * {@code LsoTemperatureBlockListenerMixin} on both data-application paths (server datapack
     * sync and client sync-packet receipt).
     *
     * <p>Not gated on {@code performance.blockScanCache}: correctness invalidation has to happen
     * whether or not the persistent cache is switched on, because the temperature-bearing block
     * set that drives pre-rejection is derived from the same data.
     */
    public static void onTemperatureBlockDataChanged(Collection<ResourceLocation> keys) {
        blockData = new ConcurrentHashMap<>();
        temperatureBearingBlocks = null;
        dataKeys = keys == null ? null : Set.copyOf(keys);
    }

    /**
     * Full replacement for {@code BlockModifier#getWorldInfluence}. {@code modifier} is only read
     * for its configured maximum spread distance, which upstream also takes from the instance.
     */
    public static float getWorldInfluence(BlockModifier modifier, Level level, BlockPos pos) {
        int maxDist = modifier.tempInfluenceMaximumDist();

        if (preRejectEnabled() && canRejectScan(level, pos, maxDist)) {
            // With no temperature-bearing block in range every visited node contributes 0, so
            // upstream's accumulator arithmetic collapses to exactly 0.0f.
            return 0.0f;
        }

        TempAccumulator acc = new TempAccumulator();
        doBlocksAndFluidsRoutine(modifier, level, pos, maxDist, acc);

        acc.hotTotal -= acc.hottestValue;
        acc.coldTotal -= acc.coldestValue;

        float hotLogValue = acc.hottestValue * (float) Math.sqrt(easyLog(acc.hotTotal));
        float coldLogValue = acc.coldestValue * (float) Math.sqrt(easyLog(acc.coldTotal));

        float result = hotLogValue + coldLogValue;

        if (result > acc.hottestValue) {
            return Math.min(acc.hottestValue + 2.5f, result);
        } else if (result < acc.coldestValue) {
            return Math.max(acc.coldestValue - 2.5f, result);
        } else {
            return result;
        }
    }

    // ---------------------------------------------------------------------------------------
    // Section-level pre-rejection
    // ---------------------------------------------------------------------------------------

    /** True only when it is provable that nothing in range can contribute; false whenever unsure. */
    private static boolean canRejectScan(Level level, BlockPos pos, int maxDist) {
        Set<Block> bearing = temperatureBearingBlocks();
        if (bearing == null) {
            return false;
        }
        if (bearing.isEmpty()) {
            return true;
        }

        int radius = scanRadius(maxDist);
        if (radius > MAX_PRE_REJECT_RADIUS) {
            return false;
        }

        int minX = pos.getX() - radius;
        int maxX = pos.getX() + radius;
        int minZ = pos.getZ() - radius;
        int maxZ = pos.getZ() + radius;
        // +1 on top: the scan seeds a second spread point at pos.above().
        int minY = Math.max(pos.getY() - radius, level.getMinBuildHeight());
        int maxY = Math.min(pos.getY() + radius + 1, level.getMaxBuildHeight() - 1);
        if (minY > maxY) {
            return false;
        }

        Predicate<BlockState> bearsTemperature = state -> bearing.contains(state.getBlock());

        for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
                ChunkAccess chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
                if (chunk == null) {
                    // Not loaded: the BFS would read it through the level anyway, so we cannot
                    // prove absence from here. Run the scan.
                    return false;
                }

                int sectionCount = chunk.getSectionsCount();
                int lowIndex = Math.max(chunk.getSectionIndex(minY), 0);
                int highIndex = Math.min(chunk.getSectionIndex(maxY), sectionCount - 1);
                if (lowIndex > highIndex) {
                    // Should be unreachable (the Y range is clamped to the level's build height),
                    // but an empty section range would read as "nothing here" — never reject on it.
                    return false;
                }

                for (int index = lowIndex; index <= highIndex; index++) {
                    LevelChunkSection section = chunk.getSection(index);
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    if (section.maybeHas(bearsTemperature)) {
                        return false;
                    }
                }
            }
        }

        return true;
    }

    /**
     * Upper bound, in blocks, on how far the BFS can travel from {@code pos}.
     *
     * <p>A step costs {@code distance / multiplier} of spread capacity, so multipliers at or below
     * 1 only ever shorten the reach — the {@code max(1.0, …)} terms keep the bound safe if LSO's
     * {@code [0, 1]} clamp is ever widened.
     *
     * <p>{@code STEP_DISPLACEMENT_BOUND} is the part that is NOT a clean derivation. Upstream
     * reuses a single {@code newPosVector} across its nested direction loops
     * ({@code BlockModifier#doBlocksAndFluidsRoutine}, the {@code newPosVector.relative(...)}
     * reassignments), so the vector accumulates instead of being rebuilt per child. When the
     * point's origin direction excludes one half of an axis pair the accumulation does not cancel,
     * and a child can be placed several blocks away on one axis while being charged 1.414 or 1.732.
     * A single expansion mutates the vector once per inner iteration, so the worst theoretical
     * displacement per step is far larger than one block and a provably safe radius would exceed
     * {@link #MAX_PRE_REJECT_RADIUS} (disabling rejection entirely). This factor covers the
     * displacements that are actually reachable in practice rather than the theoretical worst case,
     * which is precisely why {@code performance.blockScanPreReject} defaults to off.
     */
    private static int scanRadius(int maxDist) {
        double lateral = Math.max(1.0, Math.max(Config.Baked.tempInfluenceInWaterDistMultiplier,
                Config.Baked.tempInfluenceOutsideDistMultiplier));
        double vertical = Math.max(1.0, Config.Baked.tempInfluenceUpDistMultiplier);
        return (int) Math.ceil(Math.max(1, maxDist) * lateral * vertical * STEP_DISPLACEMENT_BOUND) + 2;
    }

    /** Null when LSO's block temperature data has never been observed, so nothing may be rejected. */
    private static Set<Block> temperatureBearingBlocks() {
        Set<ResourceLocation> keys = dataKeys;
        if (keys == null) {
            return null;
        }

        Set<Block> resolved = temperatureBearingBlocks;
        if (resolved != null) {
            return resolved;
        }

        Set<Block> built = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ResourceLocation key : keys) {
            if (!ForgeRegistries.BLOCKS.containsKey(key)) {
                continue;
            }
            Block block = ForgeRegistries.BLOCKS.getValue(key);
            // ForgeRegistries.BLOCKS is a defaulted registry, so an unknown key answers with air.
            // The scan early-outs on air before any data lookup, so air can never contribute and
            // must not be allowed to poison the set (it would match every populated section).
            if (block == null || block.defaultBlockState().isAir()) {
                continue;
            }
            built.add(block);
        }

        temperatureBearingBlocks = built;
        LOGGER.debug("[BuildingBridges] LSO block scan: {} temperature-bearing blocks resolved from {} data entries", built.size(), keys.size());
        return built;
    }

    // ---------------------------------------------------------------------------------------
    // The scan itself — behaviourally identical to LSO 2.4.6
    // ---------------------------------------------------------------------------------------

    private static void doBlocksAndFluidsRoutine(BlockModifier modifier, Level level, BlockPos pos, int maxDist, TempAccumulator acc) {
        HashSet<BlockPos> visitedBlockPos = new HashSet<>();
        ArrayList<SpreadPoint> visitedSpreadPoints = new ArrayList<>();
        ArrayDeque<SpreadPoint> spreadPointsToProcess = new ArrayDeque<>();

        SpreadPoint spreadPointFeetPlayer = new SpreadPoint(pos, Direction.DOWN, maxDist, 0, level);
        SpreadPoint spreadPointHeadPlayer = new SpreadPoint(pos.above(), Direction.UP, maxDist, 0, level);
        spreadPointsToProcess.add(spreadPointFeetPlayer);
        spreadPointsToProcess.add(spreadPointHeadPlayer);

        visitedBlockPos.add(spreadPointFeetPlayer.position());
        visitedBlockPos.add(spreadPointHeadPlayer.position());
        visitedSpreadPoints.add(spreadPointFeetPlayer);
        visitedSpreadPoints.add(spreadPointHeadPlayer);

        boolean hasCeiling = level.dimensionType().hasCeiling();
        // Upstream recomputes this once per dequeued node even though both terms are invariant for
        // the whole call. Note it passes the PLAYER's pos to canSeeSky, not the node's — that looks
        // like an upstream bug, but it is the shipped behaviour and is preserved verbatim here.
        boolean playerCanSeeSky = !hasCeiling || level.canSeeSky(pos);

        while (!spreadPointsToProcess.isEmpty()) {
            if (visitedBlockPos.size() > MAX_VISITED_NODES) {
                break;
            }
            SpreadPoint spreadPoint = spreadPointsToProcess.pollFirst();
            spreadPoint.setCanSeeSky(playerCanSeeSky);
            Direction oppositeDirection = spreadPoint.originalDirection().getOpposite();

            for (Direction direction : DIRECTIONS) {
                //  Avoid spreading to the direction we are coming from
                if (direction != oppositeDirection) {
                    if (!spreadPoint.isValidSpreadDirection(direction))
                        continue;
                    Vec3i newPosVector = direction.getNormal();
                    SpreadPoint spreadPoint1 = processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction, 1.0f);

                    if (spreadPoint1 != null) {
                        for (Direction direction1 : DIRECTIONS) {
                            //  Check plan diagonal blocks
                            if (direction1.getAxis() != direction.getAxis() && direction1 != oppositeDirection) {
                                if (!spreadPoint1.isValidSpreadDirection(direction))
                                    continue;
                                newPosVector = newPosVector.relative(direction1, 1);
                                SpreadPoint spreadPoint2 = processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction1, 1.414f);

                                if (spreadPoint2 != null) {
                                    for (Direction direction2 : DIRECTIONS) {
                                        //  Check 3D diagonal blocks
                                        if (direction2.getAxis() != direction1.getAxis() && direction2.getAxis() != direction.getAxis() && direction2 != oppositeDirection) {
                                            if (!spreadPoint2.isValidSpreadDirection(direction))
                                                continue;
                                            newPosVector = newPosVector.relative(direction2, 1);
                                            processDirectionTo(spreadPointsToProcess, visitedBlockPos, visitedSpreadPoints, spreadPoint, spreadPoint.position().offset(newPosVector), direction2, 1.732f);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Map<Block, List<JsonTemperatureBlock>> cache = cacheEnabled() ? blockData : new HashMap<>();

        for (SpreadPoint spreadPoint : visitedSpreadPoints) {
            processTemp(getTemperatureFromSpreadPoint(level, spreadPoint, maxDist, cache), acc);
        }
    }

    private static SpreadPoint processDirectionTo(ArrayDeque<SpreadPoint> spreadPointsToProcess, HashSet<BlockPos> visitedBlockPos, ArrayList<SpreadPoint> visitedSpreadPoints, SpreadPoint parentSpreadPoint, BlockPos newBlockPos, Direction originDirection, float distance) {
        //  Check that the new spread location isn't an already processed location
        if (!visitedBlockPos.contains(newBlockPos)) {

            SpreadPoint newSpreadPoint = parentSpreadPoint.spreadTo(newBlockPos, originDirection, distance);
            visitedBlockPos.add(newSpreadPoint.position());
            visitedSpreadPoints.add(newSpreadPoint);

            //  If it is a valid spreadPoint (= not colliding block), store the spreadPoint as to be processed
            if (newSpreadPoint.isValidSpreadPoint(originDirection)) {
                spreadPointsToProcess.addLast(newSpreadPoint);
                return newSpreadPoint;
            }
        }
        return null;
    }

    private static void processTemp(float temp, TempAccumulator acc) {
        if (temp == 0.0f)
            return;

        if (temp >= 0.0f) {
            acc.hotTotal += temp;
            if (temp > acc.hottestValue) {
                acc.hottestValue = temp;
            }
        } else {
            acc.coldTotal += temp;
            if (temp < acc.coldestValue) {
                acc.coldestValue = temp;
            }
        }
    }

    private static float easyLog(float f) {
        if (f >= 0.0f) {
            return (float) Math.log10(f + 10.0f);
        } else {
            return (float) Math.log10(-1.0f * f + 10.0f);
        }
    }

    private static float getTemperatureFromSpreadPoint(Level level, SpreadPoint spreadPoint, int maxDist, Map<Block, List<JsonTemperatureBlock>> cache) {
        BlockState blockState = capturedBlockState(level, spreadPoint);

        if (blockState.isAir()) {
            return 0.0f;
        }

        Block block = blockState.getBlock();

        List<JsonTemperatureBlock> tempPropertyList = cache.get(block);
        if (tempPropertyList == null) {
            ResourceLocation registryName = ForgeRegistries.BLOCKS.getKey(block);
            List<JsonTemperatureBlock> resolved = registryName == null ? null : TemperatureDataManager.getBlock(registryName);
            tempPropertyList = resolved == null ? NO_DATA : resolved;
            cache.put(block, tempPropertyList);
        }

        float temperature = 0.0f;
        for (JsonTemperatureBlock tempInfo : tempPropertyList) {
            if (tempInfo == null)
                continue;

            if (tempInfo.matchesState(blockState)) {
                temperature = tempInfo.temperature;
                break;
            }
        }

        return temperature == 0.0f ? temperature : temperatureAfterDistanceInfluence(temperature, spreadPoint, maxDist);
    }

    /** Falls back to a fresh read if the duck interface is somehow absent (mixin not applied). */
    private static BlockState capturedBlockState(Level level, SpreadPoint spreadPoint) {
        if (spreadPoint instanceof BbSpreadPointBlockState captured) {
            return captured.buildingbridges$capturedBlockState();
        }
        return level.getBlockState(spreadPoint.position());
    }

    private static float temperatureAfterDistanceInfluence(float tempIn, SpreadPoint spreadPoint, int maxDist) {
        float capacityConsumed = MathUtil.round((float) Math.max(maxDist - spreadPoint.spreadCapacity() - 1.0, 0) / maxDist, 2);
        return MathUtil.round((float) Math.sqrt(1 - capacityConsumed) * tempIn, 2);
    }

    // ---------------------------------------------------------------------------------------

    private static boolean cacheEnabled() {
        Boolean value = cacheEnabled;
        if (value == null) {
            value = readConfig(LsoBridgeConfig.PERF_BLOCK_SCAN_CACHE);
            cacheEnabled = value;
        }
        return value;
    }

    private static boolean preRejectEnabled() {
        Boolean value = preRejectEnabled;
        if (value == null) {
            value = readConfig(LsoBridgeConfig.PERF_BLOCK_SCAN_PRE_REJECT);
            preRejectEnabled = value;
        }
        return value;
    }

    /**
     * Both keys are documented as restart-only, so they are baked on first use. A read before the
     * common config is loaded would throw; falling back to the declared default keeps the scan
     * working rather than breaking temperature entirely.
     */
    private static boolean readConfig(ForgeConfigSpec.BooleanValue value) {
        try {
            return value.get();
        } catch (IllegalStateException e) {
            LOGGER.warn("[BuildingBridges] LSO block scan config read before config load; using default true");
            return true;
        }
    }

    /**
     * Per-call accumulator. Upstream keeps these as four mutable fields on {@code BlockModifier},
     * which is a single shared registry instance — in single player the client and server threads
     * can both be inside {@code getWorldInfluence} at once and corrupt each other's totals.
     */
    private static final class TempAccumulator {
        float coldestValue = 0.0f;
        float hottestValue = 0.0f;
        float hotTotal = 0.0f;
        float coldTotal = 0.0f;
    }
}
