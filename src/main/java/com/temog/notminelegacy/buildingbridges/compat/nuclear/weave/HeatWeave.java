package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.List;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.nuclearteam.createnuclear.api.multiblock.fluid.ReactorFluidType;
import net.nuclearteam.createnuclear.api.multiblock.rods.RodType;

/**
 * The rules of the weave's reactor heat: which rods are Veyrite and Rimerite, who a Rimerite rod's cooling is
 * boosted by, and the rod-slot geometry of Create Nuclear's blueprint. Used only by the heat mixin, so it loads
 * only when Create Nuclear and Oh No, More Meteors! are both present.
 */
public final class HeatWeave {
    private static final ResourceLocation VEYRITE_INGOT = new ResourceLocation(WeaveGate.ONMM, "veyrite_ingot");
    private static final ResourceLocation RAW_VEYRITE = new ResourceLocation(WeaveGate.ONMM, "raw_veyrite");
    private static final ResourceLocation RIMERITE_INGOT = new ResourceLocation(WeaveGate.ONMM, "rimerite_ingot");
    private static final TagKey<Item> NITRO_COOLERS = TagKey.create(Registries.ITEM, new ResourceLocation(WeaveGate.ONMM, "nitro_synergy_coolers"));
    private static final TagKey<Fluid> NITRO_FLUIDS = TagKey.create(Registries.FLUID, new ResourceLocation(WeaveGate.ONMM, "nitro_synergy_fluids"));

    /** Orthogonal neighbours of each of the 57 blueprint slots, laid out as the 9x9 diamond Create Nuclear uses (rows of 3,5,7,9,9,9,7,5,3 cells). */
    private static final int[][] NEIGHBOURS = buildNeighbours();

    private HeatWeave() {}

    public static boolean isVeyrite(RodType rod) {
        Holder<Item> item = rod.item();
        return item.is(VEYRITE_INGOT) || item.is(RAW_VEYRITE);
    }

    public static boolean isRimerite(RodType rod) {
        return rod.item().is(RIMERITE_INGOT);
    }

    /**
     * Whether a Rimerite rod in {@code slot} is boosted: a Nitrate rod (an item of #nitro_synergy_coolers) in an
     * orthogonally adjacent slot of the available layout, or a reactor fluid of #nitro_synergy_fluids. One reason is
     * enough; they do not add up.
     */
    public static boolean synergy(int slot, Map<Integer, ItemStack> rods, ReactorFluidType fluid) {
        if (fluid != null && fluid.fluid().is(NITRO_FLUIDS)) {
            return true;
        }
        if (slot < 0 || slot >= NEIGHBOURS.length) {
            return false;
        }
        for (int n : NEIGHBOURS[slot]) {
            ItemStack stack = rods.get(n);
            if (stack != null && !stack.isEmpty() && stack.is(NITRO_COOLERS)) {
                return true;
            }
        }
        return false;
    }

    private static int[][] buildNeighbours() {
        int[] widths = {3, 5, 7, 9, 9, 9, 7, 5, 3};
        int[][] grid = new int[9][9];
        int next = 0;
        for (int row = 0; row < 9; row++) {
            int start = (9 - widths[row]) / 2;
            for (int col = 0; col < 9; col++) {
                grid[row][col] = col >= start && col < start + widths[row] ? next++ : -1;
            }
        }
        int[][] result = new int[next][];
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int row = 0; row < 9; row++) {
            for (int col = 0; col < 9; col++) {
                if (grid[row][col] < 0) {
                    continue;
                }
                List<Integer> found = new java.util.ArrayList<>();
                for (int[] o : offsets) {
                    int r = row + o[0];
                    int c = col + o[1];
                    if (r >= 0 && r < 9 && c >= 0 && c < 9 && grid[r][c] >= 0) {
                        found.add(grid[r][c]);
                    }
                }
                result[grid[row][col]] = found.stream().mapToInt(Integer::intValue).toArray();
            }
        }
        return result;
    }
}
