package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

/**
 * Replaces Naturalist's default right-click behavior for glow_goop:
 * instead of placing Naturalist's own glow_goop block, the player places a
 * Glow Goop deposit (twilightforest:firefly, re-skinned) on the clicked face.
 * Active only when both naturalist and twilightforest are loaded and the
 * {@link FireflyConfig#PLACEMENT_ENABLED} toggle is on.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GlowGoopDepositPlacement {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String NATURALIST_MODID = "naturalist";
    private static final String TWILIGHTFOREST_MODID = "twilightforest";
    private static final ResourceLocation GLOW_GOOP_ITEM_ID =
            new ResourceLocation(NATURALIST_MODID, "glow_goop");
    private static final ResourceLocation FIREFLY_BLOCK_ID =
            new ResourceLocation(TWILIGHTFOREST_MODID, "firefly");

    private static Boolean active;
    private static Item glowGoopItem;
    private static Block fireflyBlock;
    private static DirectionProperty facingProperty;
    private static BooleanProperty waterloggedProperty;

    private GlowGoopDepositPlacement() {}

    public static boolean isActive() {
        if (active == null) {
            active = FireflyBridgeCompat.canUseGlowGoopPlacement();
            if (active) {
                LOGGER.info("[BuildingBridges] Glow Goop deposit right-click placement enabled");
            }
        }
        return active;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!isActive() || !FireflyConfig.bridgeEnabledMirrored() || !FireflyConfig.PLACEMENT_ENABLED.get()) {
            return;
        }

        Player player = event.getEntity();
        ItemStack stack = player.getItemInHand(event.getHand());
        Item goop = resolveGlowGoop();
        if (goop == null || !stack.is(goop)) {
            return;
        }

        event.setUseItem(Event.Result.DENY);

        Direction face = event.getFace();
        if (face == null) {
            return;
        }

        Level level = event.getLevel();
        BlockPos placePos = event.getPos().relative(face);
        BlockState existing = level.getBlockState(placePos);
        if (!existing.canBeReplaced()) {
            return;
        }

        resolveBlock();
        if (fireflyBlock == null || facingProperty == null) {
            return;
        }

        event.setUseBlock(Event.Result.DENY);

        if (level.isClientSide) {
            player.swing(event.getHand());
            event.setCancellationResult(InteractionResult.sidedSuccess(true));
            return;
        }

        BlockState newState = fireflyBlock.defaultBlockState().setValue(facingProperty, face);
        if (waterloggedProperty != null) {
            boolean waterlogged = level.getFluidState(placePos).is(FluidTags.WATER);
            newState = newState.setValue(waterloggedProperty, waterlogged);
        }
        level.setBlock(placePos, newState, 3);
        level.playSound(null, placePos, SoundEvents.HONEY_BLOCK_PLACE,
                SoundSource.BLOCKS, 1.0F, 0.9F);

        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        player.swing(event.getHand());
        event.setCancellationResult(InteractionResult.sidedSuccess(false));
    }

    private static Item resolveGlowGoop() {
        if (glowGoopItem != null) {
            return glowGoopItem;
        }
        Item item = ForgeRegistries.ITEMS.getValue(GLOW_GOOP_ITEM_ID);
        if (item == null || item == Items.AIR) {
            return null;
        }
        glowGoopItem = item;
        return item;
    }

    private static void resolveBlock() {
        if (fireflyBlock != null) {
            return;
        }
        Block block = ForgeRegistries.BLOCKS.getValue(FIREFLY_BLOCK_ID);
        if (block == null || block == Blocks.AIR) {
            return;
        }
        DirectionProperty facing = null;
        BooleanProperty waterlogged = null;
        for (Property<?> property : block.defaultBlockState().getProperties()) {
            if (property instanceof DirectionProperty dirProp && "facing".equals(dirProp.getName())) {
                facing = dirProp;
            } else if (property instanceof BooleanProperty boolProp && "waterlogged".equals(boolProp.getName())) {
                waterlogged = boolProp;
            }
        }
        if (facing == null) {
            return;
        }
        fireflyBlock = block;
        facingProperty = facing;
        waterloggedProperty = waterlogged;
    }
}
