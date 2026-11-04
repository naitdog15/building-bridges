package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Hides the AE2 meteorite compass from every creative tab (and, via {@link #shouldHide()}, from JEI) while the
 * Meteors compat has made it unobtainable. The compass crafting recipe is disabled by the meteors_ae2 data pack,
 * and its Fluix Researcher trade is stripped only when both stripFluixResearcherTrades and stripCompassTrade are
 * true. If the trade is kept the compass is still obtainable, so it is left visible. The item itself stays
 * registered ('/give' still works); this does not re-enable anything.
 *
 * Both hide paths use the same single check ({@link #shouldHide()}), so they always agree. The check reads only
 * the module gate and the config flags, not MeteorsStatus.serverPackRegistered: that flag is set only where a
 * server data pack repository is built, so a pure client joining a remote server never sets it. This is a
 * cosmetic hide only; the worst case is a hidden entry for an item the server still allows.
 *
 * Fail-safe: any problem leaves the tabs untouched. BuildCreativeModeTabContentsEvent is a MOD-bus event.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MeteorsCompassHide {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsCompassHide.class);

    private static final ResourceLocation COMPASS = new ResourceLocation("ae2", "meteorite_compass");

    private static boolean loggedFailure;

    private MeteorsCompassHide() {}

    /**
     * True when the compass should be hidden from the creative tabs and JEI: the compat is active and its
     * compass trade is really stripped (master and compass switches both true), so the item cannot be obtained.
     */
    public static boolean shouldHide() {
        return MeteorsCompatModule.isActive()
                && MeteorsCompatConfig.stripFluixResearcherTrades()
                && MeteorsCompatConfig.stripCompassTrade();
    }

    /** LOWEST priority so entries added by other mods' listeners are already in the tab when we remove. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        try {
            if (!shouldHide()) {
                return;
            }
            var entries = event.getEntries();
            List<ItemStack> toRemove = new ArrayList<>();
            for (var entry : entries) {
                ItemStack stack = entry.getKey();
                if (COMPASS.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                    toRemove.add(stack);
                }
            }
            toRemove.forEach(entries::remove);
        } catch (RuntimeException e) {
            if (!loggedFailure) {
                loggedFailure = true;
                LOGGER.warn("[BuildingBridges] Meteors compat could not hide the meteorite compass from creative tabs; leaving them", e);
            }
        }
    }
}
