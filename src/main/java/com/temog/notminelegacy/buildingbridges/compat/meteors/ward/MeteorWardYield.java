package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2Marker;
import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsAe2SitePlacer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a blocked meteor would have left behind, as collectable items (the "yield"). Nothing is built or mined; the
 * numbers come from the same formulas the impacts use where those can be reached, and from approximations
 * (DESIGN.md) otherwise:
 * <ul>
 *   <li>Oh No, More Meteors! variants: reflection into {@code ImpactFormula.compute} (ore count and lump size),
 *       {@code CraterBuilder.filler} and the ore's raw item; built-in constants when a call is not found.</li>
 *   <li>Sky Stone (BB / AE2): sky stone blocks from the site radius, a mysterious cube and certus by the site seed.</li>
 *   <li>Plain Oh My Meteors: about size/2 meteoric rock (as its loot drops) plus filler blocks.</li>
 * </ul>
 * The chest gets {@code meteorWard.chestYieldPercent} percent of this (see {@link #scale}).
 */
final class MeteorWardYield {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");

    private static final String ONMM_PKG = "com.temog.notminelegacy.ohnomoremeteors.meteor.";

    private static volatile boolean onmmTried;
    private static volatile Method variantFromEntity;
    private static volatile Method speedRollOf;
    private static volatile Method compute;
    private static volatile Method fillerOf;
    private static volatile Method recResources;
    private static volatile Method recLump;
    private static boolean warned;

    private MeteorWardYield() {}

    /** Full (100 percent) yield of a meteor. Never null; empty when nothing is known. */
    static List<ItemStack> compute(ServerLevel level, Entity meteor, String claim, int size) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        RandomSource rand = level.getRandom();
        try {
            if (MeteorsAe2Marker.CLAIM_VALUE.equals(claim)) {
                skyStone(counts, meteor, size, rand);
            } else if (isOnmmVariant(claim)) {
                onmmVariant(level, counts, meteor, claim, size, rand);
            } else {
                plain(level, counts, size, rand);
            }
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                LOGGER.warn("[BuildingBridges] Sky Ward: yield computation failed; the chest may be empty", t);
            }
        }
        return toStacks(counts);
    }

    /** Percent of a count, rounded to the nearest whole item. Percent is clamped to 0..100. */
    static int scale(int count, int percent) {
        int p = Math.max(0, Math.min(100, percent));
        if (count <= 0 || p == 0) {
            return 0;
        }
        return (int) Math.round(count * (p / 100.0D));
    }

    /** The yield scaled to {@code percent}; stacks that round to nothing are dropped. */
    static List<ItemStack> scaleAll(List<ItemStack> full, int percent) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (ItemStack s : full) {
            counts.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        Map<Item, Integer> scaled = new LinkedHashMap<>();
        for (Map.Entry<Item, Integer> e : counts.entrySet()) {
            int n = scale(e.getValue(), percent);
            if (n > 0) {
                scaled.put(e.getKey(), n);
            }
        }
        return toStacks(scaled);
    }

    // ------------------------------------------------------------------ sky stone

    private static void skyStone(Map<Item, Integer> counts, Entity meteor, int size, RandomSource rand) {
        float r = MeteorsAe2SitePlacer.radiusForSize(size);
        int blocks = (int) Math.round(4.0D / 3.0D * Math.PI * r * r * r * 0.4D);
        add(counts, item("ae2", "sky_stone_block"), blocks);
        long seed = MeteorsAe2Marker.seed(meteor);
        java.util.Random site = new java.util.Random(seed == 0L ? rand.nextLong() : seed);
        if (site.nextInt(3) == 0) {
            add(counts, item("ae2", "mysterious_cube"), 1);
        }
        add(counts, item("ae2", "certus_quartz_crystal"), site.nextInt(3) * 32);
    }

    // ------------------------------------------------------------------ plain

    private static void plain(ServerLevel level, Map<Item, Integer> counts, int size, RandomSource rand) {
        int rock = Math.max(1, Math.round(size * 0.5F));
        BlockState rockState = blockState("ohmymeteors", "meteoric_rock");
        for (int i = 0; i < rock; i++) {
            boolean any = false;
            if (rockState != null) {
                for (ItemStack d : drops(level, rockState)) {
                    add(counts, d.getItem(), d.getCount());
                    any = true;
                }
            }
            if (!any && rockState != null) {
                add(counts, rockState.getBlock().asItem(), 1);
            }
        }
        int filler = Math.max(1, Math.round(size * 1.25F));
        for (int i = 0; i < filler; i++) {
            add(counts, (rand.nextBoolean() ? Blocks.BLACKSTONE : Blocks.SMOOTH_BASALT).asItem(), 1);
        }
    }

    // ------------------------------------------------------------------ Oh No, More Meteors! variants

    private static boolean isOnmmVariant(String claim) {
        return "ohnomoremeteors:cindrite".equals(claim) || "ohnomoremeteors:rimerite".equals(claim)
                || "ohnomoremeteors:veyrite".equals(claim);
    }

    private static void onmmVariant(ServerLevel level, Map<Item, Integer> counts, Entity meteor, String claim, int size,
                                    RandomSource rand) {
        String name = claim.substring(claim.indexOf(':') + 1);
        int resources;
        int lump;
        Object variant = null;
        resolveOnmm();
        try {
            if (variantFromEntity != null) {
                variant = variantFromEntity.invoke(null, meteor);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            variant = null;
        }
        int[] impact = null;
        if (variant != null && compute != null && speedRollOf != null) {
            try {
                double roll = (double) speedRollOf.invoke(null, meteor);
                Object rec = compute.invoke(null, size, roll, variant);
                impact = new int[] {(int) recResources.invoke(rec), (int) recLump.invoke(rec)};
            } catch (ReflectiveOperationException | RuntimeException e) {
                impact = null;
            }
        }
        if (impact != null) {
            resources = impact[0];
            lump = impact[1];
        } else {
            double energy = Math.max(0.0D, size);
            resources = Mth.clamp((int) Math.round(energy * 0.45D), 1, 40);
            lump = Mth.clamp((int) Math.round(energy * 4.5D), resources, 360);
        }
        Item raw = item("ohnomoremeteors", "raw_" + name);
        int rawCount = 0;
        for (int i = 0; i < resources; i++) {
            rawCount += 1 + rand.nextInt(2);
        }
        add(counts, raw, rawCount);
        for (int i = 0; i < Math.max(0, lump - resources); i++) {
            Item filler = null;
            if (variant != null && fillerOf != null) {
                try {
                    Object st = fillerOf.invoke(null, variant, rand);
                    if (st instanceof BlockState bs) {
                        filler = bs.getBlock().asItem();
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    filler = null;
                }
            }
            if (filler == null) {
                filler = fallbackFiller(name, rand);
            }
            add(counts, filler, 1);
        }
    }

    private static Item fallbackFiller(String name, RandomSource rand) {
        double r = rand.nextDouble();
        return switch (name) {
            case "cindrite" -> (r < 0.55D ? Blocks.BLACKSTONE : r < 0.85D ? Blocks.BASALT : Blocks.SMOOTH_BASALT).asItem();
            case "rimerite" -> r < 0.5D ? Blocks.PACKED_ICE.asItem()
                    : r < 0.85D ? orDefault(item("ohnomoremeteors", "rime_worn_stone"), Blocks.STONE.asItem()) : Blocks.SNOW_BLOCK.asItem();
            default -> (r < 0.45D ? Blocks.COBBLED_DEEPSLATE : r < 0.85D ? Blocks.TUFF : Blocks.AMETHYST_BLOCK).asItem();
        };
    }

    private static synchronized void resolveOnmm() {
        if (onmmTried) {
            return;
        }
        onmmTried = true;
        try {
            ClassLoader cl = MeteorWardYield.class.getClassLoader();
            Class<?> variantCls = Class.forName(ONMM_PKG + "MeteorVariant", false, cl);
            Class<?> formula = Class.forName(ONMM_PKG + "ImpactFormula", false, cl);
            Class<?> impactRec = Class.forName(ONMM_PKG + "ImpactFormula$Impact", false, cl);
            Class<?> crater = Class.forName(ONMM_PKG + "CraterBuilder", false, cl);
            variantFromEntity = variantCls.getMethod("fromEntity", Entity.class);
            speedRollOf = formula.getMethod("speedRoll", Entity.class);
            compute = formula.getMethod("compute", int.class, double.class, variantCls);
            recResources = impactRec.getMethod("resources");
            recLump = impactRec.getMethod("lumpBlocks");
            fillerOf = crater.getMethod("filler", variantCls, RandomSource.class);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            // Oh No, More Meteors! missing or changed: the constants above are used. Not an error.
            LOGGER.debug("[BuildingBridges] Sky Ward: Oh No, More Meteors! impact formula not reachable ({}), using built-in numbers", e.toString());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static List<ItemStack> drops(ServerLevel level, BlockState state) {
        try {
            LootParams.Builder b = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                    .withParameter(LootContextParams.TOOL, ItemStack.EMPTY);
            return state.getDrops(b);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    private static BlockState blockState(String ns, String path) {
        ResourceLocation id = new ResourceLocation(ns, path);
        if (!ForgeRegistries.BLOCKS.containsKey(id)) {
            return null;
        }
        return ForgeRegistries.BLOCKS.getValue(id).defaultBlockState();
    }

    /** The registered item, or null (AIR is never returned). */
    private static Item item(String ns, String path) {
        ResourceLocation id = new ResourceLocation(ns, path);
        if (!ForgeRegistries.ITEMS.containsKey(id)) {
            return null;
        }
        Item i = ForgeRegistries.ITEMS.getValue(id);
        return i == null || i == net.minecraft.world.item.Items.AIR ? null : i;
    }

    private static Item orDefault(Item item, Item fallback) {
        return item != null ? item : fallback;
    }

    private static void add(Map<Item, Integer> counts, Item item, int n) {
        if (item != null && n > 0) {
            counts.merge(item, n, Integer::sum);
        }
    }

    private static List<ItemStack> toStacks(Map<Item, Integer> counts) {
        List<ItemStack> out = new ArrayList<>();
        for (Map.Entry<Item, Integer> e : counts.entrySet()) {
            int left = e.getValue();
            int max = Math.max(1, new ItemStack(e.getKey()).getMaxStackSize());
            while (left > 0) {
                int n = Math.min(max, left);
                out.add(new ItemStack(e.getKey(), n));
                left -= n;
            }
        }
        return out;
    }
}
