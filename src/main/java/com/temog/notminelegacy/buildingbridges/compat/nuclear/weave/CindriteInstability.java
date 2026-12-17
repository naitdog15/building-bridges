package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;
import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Cindrite instability (owner ruling 2026-12-14, replaces the plain reignition rule). Any Enlightend irradium block, live
 * or depleted, with a heated Cindrite (heat 1 or more) within 3 blocks is checked once every {@code cindriteInterval}
 * ticks (100 by default). The check rides the block's own 5-tick procedure (the emission one for live blocks, the
 * depleted one for depleted blocks), so no block ticks that did not already. One event at most per check, in this order:
 * <ul>
 * <li>sink: {@code p = 0.01 h u3}: the block drops 2 to 4 blocks, destroying what is in its way except unbreakable
 *     blocks and block entities, which stop it above them; it keeps emitting where it lands.</li>
 * <li>explode: {@code p = 0.004 h^2 u2} (half for a depleted block): one dose pulse at the spot, then an explosion of power
 *     {@code 1.5 + h}; the block is consumed.</li>
 * <li>reignite (depleted only): {@code p = 0.03 h u}: it becomes the live block one tier lower than the tier it was
 *     depleted from (the plain depleted block one below the full irradium block, the brick family the lowest tier).</li>
 * </ul>
 * {@code h} is the heat of the nearest heated Cindrite, which loses one heat step for every event. {@code u, u2, u3} are
 * fixed per block position and world seed (0.5 to 1.5), so a block always behaves the same way and its neighbours do not.
 * {@code cindriteInstability} multiplies all three chances.
 */
public final class CindriteInstability {
    static final int RADIUS = 3;
    static final int COST = 7 * 7 * 7 - 1;
    private static final double SINK = 0.01D;
    private static final double EXPLODE = 0.004D;
    private static final double REIGNITE = 0.03D;
    private static final String EL = NuclearBridge.ENLIGHTEND;
    private static final TagKey<Block> DEPLETED = TagKey.create(Registries.BLOCK, new ResourceLocation(EL, "depleted_irradium"));

    private CindriteInstability() {}

    /**
     * Runs the check for the irradium block at {@code pos} when its turn has come. Returns true when the block was moved,
     * consumed or replaced, so the caller stops working on the old state.
     */
    public static boolean check(ServerLevel level, BlockPos pos, BlockState state, boolean depleted) {
        if (!WeaveGate.instability()) {
            return false;
        }
        double instability = NuclearWeaveConfig.CINDRITE_INSTABILITY.get();
        if (instability <= 0.0D) {
            return false;
        }
        int interval = NuclearWeaveConfig.CINDRITE_INTERVAL.get();
        long hash = mix(pos.asLong() ^ level.getSeed(), 1);
        // The procedure runs every 5 ticks, so a window of 5 ticks catches it exactly once per interval.
        if (Math.floorMod(level.getGameTime() + (hash >>> 33), (long) interval) >= 5L) {
            return false;
        }
        if (!ScanBudget.tryReserve(COST)) {
            return false;
        }
        BlockPos cindrite = nearestHot(level, pos);
        if (cindrite == null) {
            return false;
        }
        int heat = WeaveScan.heatOf(level.getBlockState(cindrite));
        double u = fraction(hash) + 0.5D;
        double u2 = fraction(mix(pos.asLong() ^ level.getSeed(), 2)) + 0.5D;
        double u3 = fraction(mix(pos.asLong() ^ level.getSeed(), 3)) + 0.5D;
        String only = NuclearWeaveConfig.CINDRITE_ONLY.get();
        var random = level.getRandom();
        if (only.isEmpty() || only.equals("sink")) {
            if (random.nextDouble() < SINK * heat * u3 * instability && sink(level, pos, state, cindrite, u3)) {
                return true;
            }
        }
        if (only.isEmpty() || only.equals("explode")) {
            if (random.nextDouble() < EXPLODE * heat * heat * u2 * instability * (depleted ? 0.5D : 1.0D)
                    && pay(level, cindrite)) {
                explode(level, pos, state, heat);
                return true;
            }
        }
        if (depleted && (only.isEmpty() || only.equals("reignite"))) {
            BlockState lower = reignited(state);
            if (lower != null && random.nextDouble() < REIGNITE * heat * u * instability && pay(level, cindrite)) {
                level.setBlock(pos, lower, 3);
                return true;
            }
        }
        return false;
    }

    /** The heated Cindrite nearest the block centre within 3 blocks (the hotter one on a tie), or null. */
    private static BlockPos nearestHot(ServerLevel level, BlockPos pos) {
        BlockPos best = null;
        int bestDistance = Integer.MAX_VALUE;
        int bestHeat = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    int heat = WeaveScan.heatOf(level.getBlockState(cursor));
                    if (heat <= 0) {
                        continue;
                    }
                    int distance = dx * dx + dy * dy + dz * dz;
                    if (distance < bestDistance || (distance == bestDistance && heat > bestHeat)) {
                        best = cursor.immutable();
                        bestDistance = distance;
                        bestHeat = heat;
                    }
                }
            }
        }
        return best;
    }

    /** Takes one heat step from the Cindrite, checking it is still hot. False (nothing paid) when it is not. */
    private static boolean pay(ServerLevel level, BlockPos cindrite) {
        BlockState state = level.getBlockState(cindrite);
        BlockState cooler = WeaveScan.cooled(state);
        if (cooler == null) {
            return false;
        }
        level.setBlock(cindrite, cooler, 3);
        return true;
    }

    private static void explode(ServerLevel level, BlockPos pos, BlockState state, int heat) {
        // The pulse first: the blast removes the very blocks that would shield from it.
        NuclearBridge.instabilityPulse(level, pos, state);
        level.removeBlock(pos, false);
        level.explode(null, pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D, 1.5F + heat, Level.ExplosionInteraction.BLOCK);
    }

    private static boolean sink(ServerLevel level, BlockPos pos, BlockState state, BlockPos cindrite, double u3) {
        int depth = 2 + (int) Math.floor((u3 - 0.5D) * 2.99D);
        int landing = 0;
        for (int i = 1; i <= depth; i++) {
            BlockPos below = pos.below(i);
            if (below.getY() < level.getMinBuildHeight() || !level.isLoaded(below)) {
                break;
            }
            BlockState there = level.getBlockState(below);
            if (there.getDestroySpeed(level, below) < 0.0F || level.getBlockEntity(below) != null) {
                break;
            }
            landing = i;
        }
        if (landing == 0 || !pay(level, cindrite)) {
            return false;
        }
        for (int i = 1; i <= landing; i++) {
            BlockPos below = pos.below(i);
            if (!level.getBlockState(below).isAir()) {
                level.destroyBlock(below, false);
            }
        }
        BlockPos target = pos.below(landing);
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(target, state, 3);
        level.scheduleTick(target, state.getBlock(), 5);
        return true;
    }

    /** The live block one tier below the one this depleted block came from, or null for a block that is not depleted irradium. */
    static BlockState reignited(BlockState depleted) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(depleted.getBlock());
        if (id == null || !EL.equals(id.getNamespace()) || !depleted.is(DEPLETED)) {
            return null;
        }
        // Tiers: raw irradium block (low), the brick family (medium), the irradium block (high). The plain depleted block
        // is the full block's, so it comes back as bricks; the brick family comes back as the raw block (a full cube: the
        // stair, slab and wall shapes have no lower tier).
        String path = id.getPath().equals("depleted_irradium_block") ? "irradium_bricks"
                : id.getPath().startsWith("depleted_irradium_brick") ? "raw_irradium_block" : null;
        Block live = path == null ? null : ForgeRegistries.BLOCKS.getValue(new ResourceLocation(EL, path));
        return live == null || live == Blocks.AIR ? null : live.defaultBlockState();
    }

    private static long mix(long value, int salt) {
        long z = value + salt * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** {@code (hash & 0xFFFF) / 65535}, 0 to 1. */
    private static double fraction(long hash) {
        return (hash & 0xFFFFL) / 65535.0D;
    }
}
