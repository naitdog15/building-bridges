package com.temog.notminelegacy.buildingbridges.registry;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.block.BearDenMarkerBlock;
import com.temog.notminelegacy.buildingbridges.block.CockroachOothecaBlock;
import com.temog.notminelegacy.buildingbridges.block.FireflyHiderBlock;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class BuildingBridgesBlocks {
    private BuildingBridgesBlocks() {}

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, BuildingBridges.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, BuildingBridges.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, BuildingBridges.MODID);

    /** Hidden stone-textured marker embedded in the back wall of generated bear dens. No item form. */
    public static final RegistryObject<Block> BEAR_DEN_MARKER =
            BLOCKS.register("bear_den_marker", () ->
                    new BearDenMarkerBlock(BlockBehaviour.Properties.copy(Blocks.STONE)
                            .requiresCorrectToolForDrops()));

    public static final RegistryObject<Block> COCKROACH_OOTHECA =
            BLOCKS.register("cockroach_ootheca", () ->
                    new CockroachOothecaBlock(BlockBehaviour.Properties.copy(Blocks.TURTLE_EGG)
                            .noOcclusion()
                            .randomTicks()
                            .strength(0.35F)
                            .sound(SoundType.FROGSPAWN)));

    public static final RegistryObject<Block> FIREFLY_TALL_GRASS =
            BLOCKS.register("firefly_tall_grass", () ->
                    new FireflyHiderBlock(BlockBehaviour.Properties.copy(Blocks.GRASS)
                            .noCollission()
                            .randomTicks()
                            .instabreak()
                            .sound(SoundType.GRASS)
                            .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<Block> FIREFLY_DEAD_BUSH =
            BLOCKS.register("firefly_dead_bush", () ->
                    new FireflyHiderBlock(BlockBehaviour.Properties.copy(Blocks.DEAD_BUSH)
                            .noCollission()
                            .randomTicks()
                            .instabreak()
                            .sound(SoundType.GRASS)
                            .pushReaction(PushReaction.DESTROY)));

    public static final RegistryObject<Item> FIREFLY_TALL_GRASS_ITEM =
            ITEMS.register("firefly_tall_grass", () ->
                    new BlockItem(FIREFLY_TALL_GRASS.get(), new Item.Properties()));

    public static final RegistryObject<Item> FIREFLY_DEAD_BUSH_ITEM =
            ITEMS.register("firefly_dead_bush", () ->
                    new BlockItem(FIREFLY_DEAD_BUSH.get(), new Item.Properties()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITY_TYPES.register(bus);
    }
}
