package com.temog.notminelegacy.buildingbridges.registry;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.block.BearDenMarkerBlock;
import com.temog.notminelegacy.buildingbridges.block.CockroachOothecaBlock;
import com.temog.notminelegacy.buildingbridges.block.FireflyHiderBlock;
import com.temog.notminelegacy.buildingbridges.block.entity.QuarkHollowLogStorageBlockEntity;
import com.temog.notminelegacy.buildingbridges.compat.quark.QuarkHollowLogStorage;

import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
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

    /**
     * Backs the Nekoma's Fixed storage/display design layered onto Quark's own hollow logs.
     * {@code validBlocks} is resolved fresh inside the supplier, never cached, so the ten shared
     * woods plus Quark's own three are only ever in it when Quark is actually loaded and those ids
     * actually resolve -- with Quark absent the array comes back empty and this type sits registered
     * but inert. Registration itself is unconditional, matching the standing rule that registration
     * never gates on mod presence: only behaviour does.
     */
    public static final RegistryObject<BlockEntityType<QuarkHollowLogStorageBlockEntity>> QUARK_HOLLOW_LOG_STORAGE =
            BLOCK_ENTITY_TYPES.register("quark_hollow_log_storage", () ->
                    BlockEntityType.Builder.of(QuarkHollowLogStorageBlockEntity::new,
                            QuarkHollowLogStorage.resolveValidBlocks()).build(null));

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

    /**
     * Certus quartz ores for Aether holystone (module aether_certus). AE2 15.4.11 ships no certus ore,
     * so these are new blocks, not re-skins. Properties follow AE2's QUARTZ_PROPERTIES (strength 3/5,
     * stone sounds, any pickaxe) with holystone's map colour. Registered unconditionally like everything
     * here; worldgen, loot and the creative-tab entry are gated on AE2 + Aether being loaded.
     */
    public static final RegistryObject<Block> HOLYSTONE_CERTUS_QUARTZ_ORE =
            BLOCKS.register("holystone_certus_quartz_ore", () ->
                    new DropExperienceBlock(BlockBehaviour.Properties.of()
                            .mapColor(MapColor.WOOL)
                            .instrument(NoteBlockInstrument.BASEDRUM)
                            .strength(3.0F, 5.0F)
                            .sound(SoundType.STONE)
                            .requiresCorrectToolForDrops(), UniformInt.of(1, 3)));

    public static final RegistryObject<Block> HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE =
            BLOCKS.register("holystone_charged_certus_quartz_ore", () ->
                    new DropExperienceBlock(BlockBehaviour.Properties.of()
                            .mapColor(MapColor.WOOL)
                            .instrument(NoteBlockInstrument.BASEDRUM)
                            .strength(3.0F, 5.0F)
                            .sound(SoundType.STONE)
                            // The charged ore texture glows, so the block gives a little light (plain ore stays dark).
                            .lightLevel(state -> 4)
                            .requiresCorrectToolForDrops(), UniformInt.of(1, 3)));

    public static final RegistryObject<Item> HOLYSTONE_CERTUS_QUARTZ_ORE_ITEM =
            ITEMS.register("holystone_certus_quartz_ore", () ->
                    new BlockItem(HOLYSTONE_CERTUS_QUARTZ_ORE.get(), new Item.Properties()));

    public static final RegistryObject<Item> HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE_ITEM =
            ITEMS.register("holystone_charged_certus_quartz_ore", () ->
                    new BlockItem(HOLYSTONE_CHARGED_CERTUS_QUARTZ_ORE.get(), new Item.Properties()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITY_TYPES.register(bus);
    }
}
