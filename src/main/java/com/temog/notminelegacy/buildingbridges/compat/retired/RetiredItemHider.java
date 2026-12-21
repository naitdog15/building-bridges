package com.temog.notminelegacy.buildingbridges.compat.retired;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Hides retired duplicate items from every creative tab and from the creative search tab, and supplies the same
 * item set to the JEI plugin. Nothing is unregistered: /give, existing worlds and recipes keep working.
 *
 * Source list: config/buildingbridges/retired-items.txt (one registry id per line, '#' comments).
 *
 * Why this removes the search tab entries too (Forge 1.20.1-47.x, read from the sources jar):
 *  - ForgeHooks.onCreativeModeTabBuildContents collects each tab's stacks into one MutableHashedLinkedMap
 *    (stack -> TabVisibility), posts BuildCreativeModeTabContentsEvent, then replays the map into the tab's
 *    ItemDisplayBuilder, which fills tabContents (PARENT_*) and searchTabContents (SEARCH_*) from it.
 *    Removing a key therefore removes it from both lists, whatever its TabVisibility.
 *  - The search tab's generator only copies getSearchTabDisplayItems() of every other tab, and
 *    CreativeModeTabs.buildAllTabContents builds all CATEGORY tabs first, then the search tab. So the search
 *    tab never sees a removed stack. The handler still runs for the search tab (no tab filter) in case another
 *    mod injects stacks into it directly.
 *  - Each tab calls rebuildSearchTree() after building, so the search box index matches.
 *
 * The event is MOD bus, fires on the logical client only, and fires again when operator status or feature flags
 * change. LOWEST priority so stacks added by other mods' listeners are already in the map.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RetiredItemHider {
    private static final Logger LOGGER = LoggerFactory.getLogger(RetiredItemHider.class);
    private static final String FILE = "retired-items.txt";

    /** Resolved lazily on first use (registries are frozen by then), then immutable. Reference set: items are singletons. */
    private static volatile Set<Item> hidden;

    private RetiredItemHider() {}

    /** Items to hide. Never null, safe to call from the JEI plugin thread. */
    public static Set<Item> hiddenItems() {
        // Master switch off: hide nothing. Checked before the cache so the cached set is never poisoned.
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.RetiredItemHiderToggle.on()) return Set.of();
        Set<Item> local = hidden;
        if (local == null) {
            synchronized (RetiredItemHider.class) {
                local = hidden;
                if (local == null) {
                    local = load();
                    hidden = local;
                }
            }
        }
        return local;
    }

    /** First run: writes the bundled default list next to the config; failure leaves nothing hidden. */
    private static void copyDefault(Path file) {
        try (InputStream in = RetiredItemHider.class.getResourceAsStream("/defaults/" + FILE)) {
            if (in == null) return;
            Files.createDirectories(file.getParent());
            Files.copy(in, file);
        } catch (IOException e) {
            LOGGER.warn("[BuildingBridges] could not write default {}: {}", file, e.toString());
        }
    }

    private static Set<Item> load() {
        Set<Item> out = new ReferenceOpenHashSet<>();
        Path file = FMLPaths.CONFIGDIR.get().resolve(BuildingBridges.MODID).resolve(FILE);
        if (!Files.exists(file)) copyDefault(file);
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("[BuildingBridges] {} not readable ({}); nothing will be hidden", file, e.toString());
            return out;
        }
        for (String raw : lines) {
            String line = raw;
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            ResourceLocation id = ResourceLocation.tryParse(line);
            if (id == null) {
                LOGGER.warn("[BuildingBridges] retired-items: bad id '{}'", line);
                continue;
            }
            if (!ForgeRegistries.ITEMS.containsKey(id)) continue; // mod not installed: skip silently
            out.add(ForgeRegistries.ITEMS.getValue(id));
        }
        LOGGER.info("[BuildingBridges] retired-items: hiding {} items from creative tabs and JEI", out.size());
        return out;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        try {
            Set<Item> set = hiddenItems();
            if (set.isEmpty()) return;
            var entries = event.getEntries();
            List<ItemStack> toRemove = new ArrayList<>();
            for (var entry : entries) {
                ItemStack stack = entry.getKey();
                if (set.contains(stack.getItem())) toRemove.add(stack);
            }
            for (ItemStack stack : toRemove) entries.remove(stack);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] retired-items: could not filter tab {}; leaving it", event.getTabKey().location(), e);
        }
    }

    /** Helper for the JEI plugin: the stacks to pass to removeIngredientsAtRuntime. */
    public static List<ItemStack> hiddenStacks() {
        List<ItemStack> list = new ArrayList<>();
        for (Item item : hiddenItems()) list.add(new ItemStack(item));
        return list;
    }
}
