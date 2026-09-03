package com.temog.notminelegacy.buildingbridges.compat.nekomasfixed;

import com.temog.notminelegacy.buildingbridges.block.entity.QuarkHollowLogStorageBlockEntity;
import com.temog.notminelegacy.buildingbridges.config.NekomasQuarkConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Makes the block stored inside a Nekoma's Fixed hollow log survive the log being broken. Today
 * only shears give it back ({@code HollowLogBlock.use}'s {@code Items.SHEARS} branch) -- a pickaxe or an
 * axe just breaks the block outright and voids whatever was stuffed inside it, since the twelve
 * loot tables are plain self-drops with no {@code copy_nbt}, and {@code HollowLogBlock} overrides
 * neither {@code onRemove} nor {@code playerWillDestroy}.
 *
 * <p><b>Why a Forge event and not a mixin.</b> Fixing this on the block itself would mean
 * overriding a vanilla-inherited method ({@code getDrops}/{@code m_49635_}, or an {@code onRemove}
 * NF doesn't even declare), and no BB mixin on a nekomasfixed class may select a
 * vanilla-inherited method -- the shipped jar is SRG-reobfuscated and {@code nekomasfixed} is
 * deliberately off this module's compile classpath, so the Mixin AP generates no refmap entry for
 * such a selector (see {@code NekomasHollowLogTypeMappingMixin}'s javadoc for the full
 * reasoning). {@link BlockEvent.BreakEvent} is not a workaround here -- it is the only mechanism
 * that reaches this behaviour at all.
 *
 * <p><b>How it stays exactly-once.</b> {@code BlockEvent.BreakEvent} fires server-side, before the
 * block is actually removed, so the block entity is still present and readable. NF's own {@code
 * HollowLogBlockEntity implements Container} with {@code getContainerSize() == 1}, so it is
 * reachable with zero NF imports -- read it as a plain vanilla {@link Container}. Creative breaks
 * are skipped ({@code isCreative()}), matching vanilla's own no-drop behaviour there. Each
 * non-empty slot is copied, the slot is cleared, THEN the copy is popped -- clearing before
 * popping means nothing can hand out the same stack twice, and this is the only handler that ever
 * empties the container outside {@code use}'s shears branch, so there is no second path that could
 * double-drop the same stack. Every other way a hollow log can leave the world -- an explosion, a
 * piston (vanilla refuses to push a block entity, but Quark's Pistons Move Tile Entities module
 * will, carrying the block entity's NBT along with it), a mob or fire -- raises no {@code
 * BreakEvent} at all, so this handler simply never runs for them.
 *
 * <p>Registered at {@link EventPriority#LOWEST} with the default {@code receiveCanceled = false}:
 * a claim or protection mod that vetoes the break has then already cancelled the event and this
 * handler is skipped entirely, rather than emptying a log that is about to stay standing.
 *
 * <p><b>What is preserved, what is not.</b> Only the item list is cleared, never the stored {@code
 * BlockState} -- NF's own flower-pot refund in {@code getDrops} (adding a loose {@code
 * Items.FLOWER_POT} when the stored state is a non-bare potted variant) still fires normally,
 * since it reads the stored state independently of the item list this handler clears. Known,
 * accepted gap: explosions, fire and mob griefing still void the contents, since none of those
 * paths raise {@code BlockEvent.BreakEvent} -- covering them would need the vanilla-method
 * override this mixin architecture cannot reach.
 *
 * <p><b>The Quark branch.</b> The same break event also covers {@link QuarkHollowLogStorageBlockEntity}
 * -- BB's own block entity that Quark's three surviving hollow logs pick up once Nekoma's Fixed's
 * storage/display design is layered onto them. That type only ever exists when both mods are
 * loaded, so checking for it by {@code instanceof} is already the whole gate: no mod-presence check
 * is needed here, and this class stays free of any Quark import.
 */
public final class NekomasHollowLogContentsDrop {

    private static final TagKey<Block> HOLLOW_LOGS_TAG =
            TagKey.create(Registries.BLOCK, new ResourceLocation("nekomasfixed", "hollow_logs"));

    private NekomasHollowLogContentsDrop() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NekomasHollowLogContentsDrop.class);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!NekomasQuarkConfig.DROP_STORED_CONTENTS_ON_BREAK.get()) {
            return;
        }

        Player player = event.getPlayer();
        if (player == null || player.isCreative()) {
            return;
        }

        if (!(event.getLevel() instanceof Level level)) {
            return;
        }

        BlockPos pos = event.getPos();
        BlockEntity blockEntity = level.getBlockEntity(pos);

        if (blockEntity instanceof QuarkHollowLogStorageBlockEntity storage) {
            for (ItemStack drop : storage.extractContentsForDrop()) {
                Block.popResource(level, pos, drop);
            }
            return;
        }

        BlockState state = event.getState();
        if (!state.is(HOLLOW_LOGS_TAG)) {
            return;
        }

        if (!(blockEntity instanceof Container container)) {
            return;
        }

        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            ItemStack stack = container.getItem(slot);
            if (stack.isEmpty()) {
                continue;
            }

            ItemStack drop = stack.copy();
            container.setItem(slot, ItemStack.EMPTY);
            Block.popResource(level, pos, drop);
        }
    }
}
