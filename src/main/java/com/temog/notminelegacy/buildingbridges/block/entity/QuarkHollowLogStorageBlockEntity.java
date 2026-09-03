package com.temog.notminelegacy.buildingbridges.block.entity;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * BB's own one-slot storage/display block entity for the three Quark hollow logs the
 * {@code QuarkHollowLogStorageMixin} upgrade rides on. Deliberately not a copy of Nekoma's Fixed's
 * {@code HollowLogBlockEntity} class -- this type belongs to buildingbridges, stores under its own
 * NBT keys ({@code BBStoredBlock} / {@code BBStoredItem}, never NF's {@code StoredBlock} /
 * {@code Items}), and makes one behavioural choice NF's block never had to: {@link WorldlyContainer}
 * with every face exposing zero slots, so a hopper sitting against a Quark hollow log can neither
 * push a block into it nor suck one back out. NF's block only ever implements bare {@link Container},
 * so a hopper works on it; this is BB's own call on BB's own block entity, not a patch to NF's.
 *
 * <p>Two independent pieces of state travel together: {@link #storedState}, what gets rendered and
 * what its light emission comes from, and a single-slot item list, what gets handed back on
 * retrieval. Nothing here is tied to Quark or Nekoma's Fixed -- every import is vanilla or Forge, so
 * this class classloads unconditionally and safely, exactly like the rest of
 * {@code buildingbridges.block}.
 */
public class QuarkHollowLogStorageBlockEntity extends BlockEntity implements Container, WorldlyContainer {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int[] NO_SLOTS = new int[0];

    private BlockState storedState = Blocks.AIR.defaultBlockState();
    private NonNullList<ItemStack> storedStack = NonNullList.withSize(1, ItemStack.EMPTY);

    public QuarkHollowLogStorageBlockEntity(BlockPos pos, BlockState state) {
        super(BuildingBridgesBlocks.QUARK_HOLLOW_LOG_STORAGE.get(), pos, state);
    }

    public BlockState getStoredState() {
        return storedState;
    }

    public ItemStack getStoredStack() {
        return storedStack.get(0);
    }

    /**
     * Writes both halves of the stored state, marks the block entity dirty, and -- server-side only
     * -- pushes the change to clients and asks the light engine to re-check this position. The block
     * entity never writes a new {@code BlockState} of its own (unlike NF's log, which flips a
     * {@code light_level}/{@code filled} property that carries the light-engine update for free), so
     * every store and every retrieval has to trigger that check by hand or a stored lantern's glow
     * would never actually propagate.
     */
    public void setStored(ItemStack stack, BlockState state) {
        this.storedState = state;
        this.storedStack.set(0, stack);
        setChanged();

        if (level != null && !level.isClientSide) {
            BlockState blockState = getBlockState();
            level.sendBlockUpdated(worldPosition, blockState, blockState, 3);
            level.getLightEngine().checkBlock(worldPosition);
        }
    }

    /**
     * Empties both fields and hands back what a break should drop: the stored item stack (if any),
     * plus a loose {@link Items#FLOWER_POT} when the stored state is a potted variant that isn't the
     * bare pot itself -- mirroring the flower-pot refund Nekoma's Fixed's own {@code getDrops} makes,
     * since a potted plant's pot is otherwise lost with no way to get it back.
     */
    public List<ItemStack> extractContentsForDrop() {
        List<ItemStack> drops = new ArrayList<>(2);
        if (storedState.is(BlockTags.FLOWER_POTS) && storedState.getBlock() != Blocks.FLOWER_POT) {
            drops.add(new ItemStack(Items.FLOWER_POT));
        }
        ItemStack stack = storedStack.get(0);
        if (!stack.isEmpty()) {
            drops.add(stack.copy());
        }

        storedState = Blocks.AIR.defaultBlockState();
        storedStack.set(0, ItemStack.EMPTY);
        setChanged();
        return drops;
    }

    // ── NBT ────────────────────────────────────────────────────────────────

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);

        DataResult<Tag> encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, storedState);
        encoded.error().ifPresent(error -> LOGGER.error(
                "buildingbridges: could not save the block stored in the Quark hollow log at {}: {}",
                worldPosition, error.message()));
        // No key at all on an encode failure, matching Nekoma's Fixed's own tolerance -- the log
        // loads back empty rather than holding something the renderer can never draw again.
        encoded.result().ifPresent(value -> tag.put("BBStoredBlock", value));

        CompoundTag itemTag = new CompoundTag();
        ContainerHelper.saveAllItems(itemTag, storedStack, false);
        tag.put("BBStoredItem", itemTag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);

        storedState = tag.contains("BBStoredBlock", Tag.TAG_COMPOUND)
                ? BlockState.CODEC.parse(NbtOps.INSTANCE, tag.get("BBStoredBlock"))
                        .resultOrPartial(error -> LOGGER.error(
                                "buildingbridges: unreadable block stored in the Quark hollow log at {}: {}",
                                worldPosition, error))
                        .orElse(Blocks.AIR.defaultBlockState())
                : Blocks.AIR.defaultBlockState();

        storedStack = NonNullList.withSize(1, ItemStack.EMPTY);
        if (tag.contains("BBStoredItem", Tag.TAG_COMPOUND)) {
            ContainerHelper.loadAllItems(tag.getCompound("BBStoredItem"), storedStack);
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        if (tag != null) {
            load(tag);
        }
    }

    // ── Container ─────────────────────────────────────────────────────────

    @Override
    public int getContainerSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return storedStack.get(0).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return storedStack.get(0);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack result = ContainerHelper.removeItem(storedStack, 0, amount);
        if (!result.isEmpty()) {
            setChanged();
        }
        return result;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(storedStack, 0);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        storedStack.set(0, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        storedStack.clear();
    }

    // ── WorldlyContainer -- no face exposes a slot, so no hopper can reach this ─────────────────

    @Override
    public int[] getSlotsForFace(Direction side) {
        return NO_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
        return false;
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
        return false;
    }
}
