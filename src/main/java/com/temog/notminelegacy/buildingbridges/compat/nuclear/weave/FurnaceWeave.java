package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.List;

import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * What the weave does to a burning Nuclear Furnace, from one scheduler over the registry of burning furnaces (never per
 * receiver). Every 20 ticks: heated Cindrite beside the furnace makes it burn extra fuel (overdrive), the extra
 * clamped so it never takes {@code fuelTime} below 0 (the furnace's own per-tick decrement is left alone). Every 200
 * ticks: the furnace melts one frost step off each Rimerite block on its faces.
 */
public final class FurnaceWeave {
    private static final ResourceLocation NUCLEAR_FURNACE = new ResourceLocation("enlightened_end", "nuclear_furnace");
    /** Diagnostic counter in the furnace's data: the fuel ticks the overdrive has burnt in total. */
    public static final String EXTRA_KEY = "bb_weave_extra";
    private static final String FUEL = "fuelTime";

    private FurnaceWeave() {}

    /** Called at the end of every server level tick. */
    public static void tick(ServerLevel level) {
        long time = level.getGameTime();
        if (time % 20L != 0L) {
            return;
        }
        boolean overdrive = NuclearWeaveConfig.FURNACE_OVERDRIVE.get();
        boolean melt = NuclearWeaveConfig.FURNACE_MELT.get() && time % 200L == 0L;
        if (!overdrive && !melt) {
            return;
        }
        List<BlockPos> furnaces = ActiveRegistries.furnaces(level);
        for (BlockPos pos : furnaces) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            BlockEntity be = NUCLEAR_FURNACE.equals(ForgeRegistries.BLOCKS.getKey(state.getBlock())) ? level.getBlockEntity(pos) : null;
            if (be == null || be.getPersistentData().getDouble(FUEL) <= 0.0D) {
                ActiveRegistries.unregisterFurnace(level, pos);
                continue;
            }
            if (overdrive) {
                drain(level, pos, be);
            }
            if (melt) {
                for (Direction face : Direction.values()) {
                    BlockPos side = pos.relative(face);
                    BlockState next = WeaveScan.melted(level.getBlockState(side));
                    if (next != null) {
                        level.setBlock(side, next, 3);
                    }
                }
            }
        }
    }

    private static void drain(ServerLevel level, BlockPos pos, BlockEntity be) {
        double[] field = WeaveScan.field(level, pos);
        if (field == null || field[WeaveScan.W] <= 0.0D) {
            return;
        }
        CompoundTag data = be.getPersistentData();
        double fuel = data.getDouble(FUEL);
        double extra = Math.min(fuel, 10.0D * Math.min(field[WeaveScan.W], 3.0D));
        if (extra > 0.0D) {
            data.putDouble(FUEL, fuel - extra);
            data.putDouble(EXTRA_KEY, data.getDouble(EXTRA_KEY) + extra);
            be.setChanged();
        }
    }
}
