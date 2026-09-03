package com.temog.notminelegacy.buildingbridges.compat.quark;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Data and admission rules shared by every part of the Quark hollow-log upgrade
 * ({@code QuarkHollowLogStorageBlockEntity}, {@code QuarkHollowLogStorageMixin},
 * {@code BuildingBridgesBlocks}). Import-free of Quark itself -- every id below is resolved through
 * {@link ForgeRegistries#BLOCKS} at the use site, never through a Quark class reference, so this
 * class classloads safely with or without Quark installed.
 *
 * <p>{@link #canStore} is Nekoma's Fixed's own {@code HollowLogBlockEntity.canStoreBlock} predicate,
 * copied line for line rather than reinvented -- the two mods' admission rules are meant to feel
 * identical, and drifting from NF's exact conditions would be a silent behaviour change nobody asked
 * for.
 */
public final class QuarkHollowLogStorage {

    /**
     * The thirteen {@code quark:hollow_*} ids the storage upgrade applies to: the ten vanilla-wood
     * logs Quark shares with Nekoma's Fixed, plus Quark's own three woods (blossom, azalea,
     * ancient). {@code ascended_quark}'s six Aether hollow logs are {@code HollowPillarBlock}
     * instances too but are deliberately not in this set -- see {@link #isUpgradeTarget}.
     */
    private static final Set<String> HOLLOW_LOG_PATHS = Set.of(
            "hollow_oak_log", "hollow_spruce_log", "hollow_birch_log", "hollow_jungle_log",
            "hollow_acacia_log", "hollow_dark_oak_log", "hollow_mangrove_log", "hollow_cherry_log",
            "hollow_crimson_stem", "hollow_warped_stem",
            "hollow_blossom_log", "hollow_azalea_log", "hollow_ancient_log");

    private static final String QUARK_NAMESPACE = "quark";

    /** Quark's own bore, {@code 2..14} on every axis -- identical to Nekoma's Fixed's {@code CORE}. */
    public static final VoxelShape CORE = Block.box(2.0D, 2.0D, 2.0D, 14.0D, 14.0D, 14.0D);

    private QuarkHollowLogStorage() {}

    /**
     * Resolves the thirteen ids fresh, tolerating a miss on each -- the block-entity type's
     * {@code validBlocks} array. With Quark absent every lookup misses and the returned array is
     * empty, which is what leaves the type registered but inert.
     */
    public static Block[] resolveValidBlocks() {
        List<Block> blocks = new ArrayList<>(HOLLOW_LOG_PATHS.size());
        for (String path : HOLLOW_LOG_PATHS) {
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(QUARK_NAMESPACE, path));
            if (block != null) {
                blocks.add(block);
            }
        }
        return blocks.toArray(new Block[0]);
    }

    /**
     * Whether {@code block} is one of the thirteen ids above, resolved fresh by looking the block's
     * own registry name back up -- never cached. This is what keeps {@code ascended_quark}'s six
     * {@code HollowPillarBlock} subclasses out of the upgrade without an import of their mod: their
     * ids simply aren't in the set, so {@code newBlockEntity} returns {@code null} for them.
     */
    public static boolean isUpgradeTarget(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        return id != null && QUARK_NAMESPACE.equals(id.getNamespace()) && HOLLOW_LOG_PATHS.contains(id.getPath());
    }

    /**
     * Mirrors {@code HollowLogBlockEntity.canStoreBlock} exactly: refuse when the bore already holds
     * something, refuse a shulker box outright, accept any full-cube block on any axis, and
     * otherwise -- only on a non-vertical log -- accept a small flower, a flower pot, a torch, a
     * soul torch, a lantern or a soul lantern.
     */
    public static boolean canStore(BlockState storedBlock, BlockItem blockItem, boolean vertical) {
        if (!storedBlock.isAir()) {
            return false;
        }

        BlockState blockItemState = blockItem.getBlock().defaultBlockState();
        if (blockItemState.is(BlockTags.SHULKER_BOXES)) {
            return false;
        }
        if (blockItemState.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) == Shapes.block()) {
            return true;
        }
        if (!vertical) {
            return blockItemState.is(BlockTags.SMALL_FLOWERS) || blockItemState.is(Blocks.FLOWER_POT)
                    || blockItemState.is(Blocks.TORCH) || blockItemState.is(Blocks.SOUL_TORCH)
                    || blockItemState.is(Blocks.LANTERN) || blockItemState.is(Blocks.SOUL_LANTERN);
        }
        return false;
    }

    /**
     * The potted variant of {@code plant}, through Forge's own {@code FlowerPotBlock.getFullPotsView()}
     * -- resolved by the plant's registry id, exactly like Nekoma's Fixed does it. The {@code null}
     * return is deliberate and must never be collapsed away: membership in {@code BlockTags.FLOWERS}
     * does not guarantee a potted mapping exists (tall flowers have none), so a caller that assumes
     * the map always has an entry would NPE the first time someone tries to pot a sunflower.
     */
    @Nullable
    public static Supplier<? extends Block> pottedFor(Block plant) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(plant);
        if (id == null) {
            return null;
        }
        return ((FlowerPotBlock) Blocks.FLOWER_POT).getFullPotsView().get(id);
    }

    /**
     * Same loose heuristic Nekoma's Fixed's own {@code HollowLogBlock.isGlassLike} uses: a
     * registry-path substring match on {@code "glass"}. Used only to decide whether storing a block
     * should clear the log's waterlogged state -- water still shows through a pane or a glass block
     * left in the bore.
     */
    public static boolean isGlassLike(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return id != null && id.getPath().contains("glass");
    }
}
