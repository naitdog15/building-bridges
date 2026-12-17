package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.EnlightendOreDropsConfig;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Enlightend's ore blocks are plain blocks, so mining them gave no experience. This gives each the
 * experience of a vanilla ore, sampled from that ore's own block so it always matches:
 * <ul>
 *   <li>Malachite Ore: Coal Ore (0 to 2).</li>
 *   <li>Adamantite Node: Nether Gold Ore (0 to 1).</li>
 * </ul>
 * Fortune does not change it, and Silk Touch or a wrong tool gives nothing, like vanilla ores.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class EnlightendOreExperience {
    private static final Map<ResourceLocation, Supplier<Block>> EXPERIENCE_LIKE = Map.of(
            new ResourceLocation("enlightened_end", "malachite_ore"), () -> Blocks.COAL_ORE,
            new ResourceLocation("enlightened_end", "adamantite_node"), () -> Blocks.NETHER_GOLD_ORE);

    private EnlightendOreExperience() {}

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !EnlightendOreDropsConfig.ORE_EXPERIENCE.get()) {
            return;
        }
        BlockState state = event.getState();
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        Supplier<Block> like = id == null ? null : EXPERIENCE_LIKE.get(id);
        if (like == null) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isCreative()
                || EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, player.getMainHandItem()) > 0
                || !ForgeHooks.isCorrectToolForDrops(state, player)
                || !state.canHarvestBlock(level, event.getPos(), player)) {
            return;
        }
        event.setExpToDrop(like.get().defaultBlockState().getExpDrop(level, level.random, event.getPos(), 0, 0));
    }
}
