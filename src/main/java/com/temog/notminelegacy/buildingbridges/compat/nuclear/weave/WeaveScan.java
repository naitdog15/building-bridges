package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;
import com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The weave's source fields: what the blocks around an Enlightend radiation source (an irradium block, the furnace, the
 * bomb) do to what it gives off. One scan of the 7x7x7 cube around the source (Chebyshev radius 3, kernel 1.0 / 0.5 /
 * 0.25 by distance) reads three numbers: {@code S} the Meteoric absorber weight (rock 1, alloy 3), {@code W} the heat of
 * the Cindrite (heat / 3 each, scaled by the shielding between), and {@code F} the frost of the Rimerite on the six
 * faces. ONMM's block states are read by property name ({@code heat}, {@code frost}) so there is no compile dependency.
 * Source scans are cached (see {@link SourceFieldCache}) and counted against {@link ScanBudget}.
 */
public final class WeaveScan {
    public static final int RADIUS = 3;
    /** Block reads of one scan: the 7x7x7 cube without its centre. */
    public static final int COST = 7 * 7 * 7 - 1;
    public static final int S = 0;
    public static final int W = 1;
    public static final int F = 2;

    private static final TagKey<Block> ABSORBER = TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "radiation_absorber"));
    private static final TagKey<Block> DENSE = TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "radiation_absorber_dense"));

    private enum Kind { NONE, CINDRITE, RIMERITE }

    /** What an ONMM block is to the weave: its kind and the state property that carries its heat or frost. */
    private record Info(Kind kind, IntegerProperty property) {}

    private static final Info NO_INFO = new Info(Kind.NONE, null);
    private static final Map<Block, Info> INFO = new IdentityHashMap<>();
    /** Sources whose scan waits in the budget queue, so one source is never queued twice. Server thread only. */
    private static final Set<PendingKey> PENDING = new HashSet<>();
    /** Shield rays one scan traces; past them a heated block takes the mean shield of the rays traced. */
    public static final int MAX_RAYS = 24;
    /** Worst-case reads of one scan: the cube plus {@link #MAX_RAYS} rays of the longest length (a bomb is off-centre). */
    public static final int RESERVE = COST + MAX_RAYS * ScanBudget.rayCost(3.5D * Math.sqrt(3.0D) + 1.0D);

    private record PendingKey(ResourceKey<Level> dimension, long pos) {}

    private WeaveScan() {}

    private static Info info(Block block) {
        Info info = INFO.get(block);
        if (info == null) {
            info = NO_INFO;
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            if (id != null && WeaveGate.ONMM.equals(id.getNamespace())) {
                Kind kind = "cindrite".equals(id.getPath()) ? Kind.CINDRITE : "rimerite".equals(id.getPath()) ? Kind.RIMERITE : Kind.NONE;
                Property<?> property = block.getStateDefinition().getProperty(kind == Kind.CINDRITE ? "heat" : "frost");
                if (kind != Kind.NONE && property instanceof IntegerProperty integer) {
                    info = new Info(kind, integer);
                }
            }
            INFO.put(block, info);
        }
        return info;
    }

    /** The heat (0..3) of a world Cindrite block, 0 for anything else. */
    public static int heatOf(BlockState state) {
        Info info = info(state.getBlock());
        return info.kind() == Kind.CINDRITE ? state.getValue(info.property()) : 0;
    }

    /** The frost (0..3) of a world Rimerite block, 0 for anything else. */
    public static int frostOf(BlockState state) {
        Info info = info(state.getBlock());
        return info.kind() == Kind.RIMERITE ? state.getValue(info.property()) : 0;
    }

    /** The same block with one heat step less, or null when it is not Cindrite or has no heat. */
    public static BlockState cooled(BlockState state) {
        Info info = info(state.getBlock());
        if (info.kind() != Kind.CINDRITE) {
            return null;
        }
        int heat = state.getValue(info.property());
        return heat > 0 ? state.setValue(info.property(), heat - 1) : null;
    }

    public static boolean isRimerite(BlockState state) {
        return info(state.getBlock()).kind() == Kind.RIMERITE;
    }

    /** The same block with one frost step less, or null when it is not Rimerite or has no frost. */
    public static BlockState melted(BlockState state) {
        Info info = info(state.getBlock());
        if (info.kind() != Kind.RIMERITE) {
            return null;
        }
        int frost = state.getValue(info.property());
        return frost > 0 ? state.setValue(info.property(), frost - 1) : null;
    }

    private static double kernel(int distance) {
        return distance <= 1 ? 1.0D : distance == 2 ? 0.5D : 0.25D;
    }

    /** Dose multiplier of the Cindrite: {@code min(1 + 0.6 W, 3)}. */
    public static double cindriteAmp(double w) {
        return Math.min(1.0D + 0.6D * w, 3.0D);
    }

    /** Dose multiplier of the Rimerite frost: {@code 1 - min(0.30, 0.025 F)}. */
    public static double rimeriteDamp(double frost) {
        return 1.0D - Math.min(0.30D, 0.025D * frost);
    }

    /** Fraction of the dose the Meteoric blocks soak up: {@code 0.80 (1 - exp(-S / 14))}. */
    public static double meteoricAbsorb(double s) {
        return 0.80D * (1.0D - Math.exp(-s / 14.0D));
    }

    /** Burst multiplier of the Cindrite for a bomb: {@code min(1 + 0.25 W, 1.5)}. */
    public static double bombCindrite(double w) {
        return Math.min(1.0D + 0.25D * w, 1.5D);
    }

    /**
     * The cached field of a source: {@code {S, W, F}}. On a miss it scans, if the tick's read budget holds the worst case.
     * When it does not, the scan is queued for a later tick and this returns the source's last field if its entry only
     * timed out, or null when there is none (new, or a block near it changed): the caller then leaves out this round.
     */
    public static double[] field(ServerLevel level, BlockPos pos) {
        SourceFieldCache.Entry cached = SourceFieldCache.get(level, pos);
        if (cached != null) {
            return cached.values();
        }
        if (ScanBudget.tryReserve(RESERVE)) {
            double[] values = measured(level, pos);
            SourceFieldCache.put(level, pos, values);
            return values;
        }
        PendingKey key = new PendingKey(level.dimension(), pos.asLong());
        if (PENDING.add(key)) {
            BlockPos at = pos.immutable();
            ResourceKey<Level> dimension = level.dimension();
            boolean queued = ScanBudget.defer(RESERVE, dimension, () -> {
                PENDING.remove(key);
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                ServerLevel now = server == null ? null : server.getLevel(dimension);
                if (now == null || !now.isLoaded(at) || SourceFieldCache.get(now, at) != null) {
                    ScanBudget.settle(RESERVE, 0);
                    return;
                }
                SourceFieldCache.put(now, at, measured(now, at));
            }, () -> PENDING.remove(key));
            if (!queued) {
                PENDING.remove(key);
            }
        }
        // While the rescan waits, a source whose entry only timed out keeps its last field (a block change drops it).
        return SourceFieldCache.stale(level, pos);
    }

    /** A reserved scan: runs it and settles the budget to the reads it really made. */
    private static double[] measured(ServerLevel level, BlockPos pos) {
        long before = NuclearBridge.rayReads();
        double[] values = compute(level, pos, Vec3.atCenterOf(pos));
        ScanBudget.settle(RESERVE, COST + (int) (NuclearBridge.rayReads() - before));
        return values;
    }

    public static void clearPending() {
        PENDING.clear();
    }

    /** The scan itself, uncached and uncharged (callers charge it). {@code centre} is where the source radiates from (a bomb is not on a block centre). */
    public static double[] compute(ServerLevel level, BlockPos pos, Vec3 centre) {
        double s = 0.0D;
        double w = 0.0D;
        double f = 0.0D;
        int rays = 0;
        double shieldSum = 0.0D;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean shielding = NuclearBridgeConfig.SHIELDING.get();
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
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    int d = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                    double k = kernel(d);
                    if (state.is(DENSE)) {
                        s += 3.0D * k;
                    } else if (state.is(ABSORBER)) {
                        s += k;
                    }
                    Info info = info(state.getBlock());
                    if (info.kind() == Kind.CINDRITE) {
                        int heat = state.getValue(info.property());
                        if (heat > 0) {
                            double part = heat / 3.0D * k;
                            if (shielding) {
                                double factor;
                                if (rays < MAX_RAYS) {
                                    factor = NuclearBridge.shieldBetween(level, centre, Vec3.atCenterOf(cursor), pos);
                                    shieldSum += factor;
                                    rays++;
                                } else {
                                    factor = shieldSum / rays;
                                }
                                part *= factor;
                            }
                            w += part;
                        }
                    } else if (info.kind() == Kind.RIMERITE && d == 1
                            && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) == 1) {
                        f += state.getValue(info.property());
                    }
                }
            }
        }
        return new double[] {s, w, f};
    }
}
