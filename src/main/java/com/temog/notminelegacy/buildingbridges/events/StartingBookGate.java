package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.QuietStartConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Takes back the book or guide that a mod hands every new player (Tinkers' Construct, Alex's Mobs, and the Aether's
 * Book of Lore on entry). The item list and windows are in {@link QuietStartConfig}.
 *
 * <p>It only ever removes copies that APPEAR during a short window: the first login of a player who has never played,
 * and just after a dimension change. Each player's count of the listed items is sampled once a second while no window
 * is open, so the window compares against the last sample from before the gift and takes out only the increase. A book
 * the player already carries, crafts or finds outside those windows is never touched.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class StartingBookGate {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int SAMPLE_INTERVAL = 20;
    private static final int SCAN_INTERVAL = 10;

    private static final class State {
        Map<Item, Integer> baseline = new HashMap<>();
        long windowEnd = -1L;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private StartingBookGate() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !QuietStartConfig.REMOVE_STARTING_BOOKS.get()) return;
        State state = new State();
        STATES.put(player.getUUID(), state);
        boolean neverPlayed = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0;
        if (neverPlayed) {
            // Brand-new player: nothing listed can belong to them yet, so the baseline stays empty.
            state.windowEnd = player.level().getGameTime() + QuietStartConfig.LOGIN_WINDOW_TICKS.get();
        } else {
            state.baseline = count(player, listed());
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !QuietStartConfig.REMOVE_STARTING_BOOKS.get()) return;
        State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
        // Keep the last sample from before the change: the gift may already be in the inventory by now.
        state.windowEnd = player.level().getGameTime() + QuietStartConfig.DIMENSION_WINDOW_TICKS.get();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        State state = STATES.get(player.getUUID());
        if (state == null) return;
        long now = player.level().getGameTime();
        boolean windowOpen = now <= state.windowEnd;
        if (!windowOpen) {
            if (now % SAMPLE_INTERVAL == 0) {
                state.baseline = QuietStartConfig.REMOVE_STARTING_BOOKS.get() ? count(player, listed()) : new HashMap<>();
            }
            return;
        }
        if (now % SCAN_INTERVAL != 0 || !QuietStartConfig.REMOVE_STARTING_BOOKS.get()) return;
        Set<Item> items = listed();
        if (items.isEmpty()) return;
        Map<Item, Integer> current = count(player, items);
        for (Map.Entry<Item, Integer> entry : current.entrySet()) {
            int extra = entry.getValue() - state.baseline.getOrDefault(entry.getKey(), 0);
            if (extra > 0) {
                int removed = remove(player, entry.getKey(), extra);
                if (removed > 0) {
                    LOGGER.info("[BuildingBridges] Removed {} starting {} from {}", removed,
                            ForgeRegistries.ITEMS.getKey(entry.getKey()), player.getGameProfile().getName());
                }
            }
        }
    }

    private static Set<Item> listed() {
        Set<Item> items = new HashSet<>();
        List<? extends String> ids = QuietStartConfig.STARTING_BOOK_ITEMS.get();
        for (String id : ids) {
            ResourceLocation key = ResourceLocation.tryParse(id);
            if (key != null && ForgeRegistries.ITEMS.containsKey(key)) {
                items.add(ForgeRegistries.ITEMS.getValue(key));
            }
        }
        return items;
    }

    private static Map<Item, Integer> count(ServerPlayer player, Set<Item> items) {
        Map<Item, Integer> counts = new HashMap<>();
        if (items.isEmpty()) return counts;
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && items.contains(stack.getItem())) {
                counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    private static int remove(ServerPlayer player, Item item, int amount) {
        Inventory inv = player.getInventory();
        int removed = 0;
        for (int i = inv.getContainerSize() - 1; i >= 0 && removed < amount; i--) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty() && stack.getItem() == item) {
                int take = Math.min(stack.getCount(), amount - removed);
                stack.shrink(take);
                removed += take;
            }
        }
        if (removed > 0) player.containerMenu.broadcastChanges();
        return removed;
    }
}
