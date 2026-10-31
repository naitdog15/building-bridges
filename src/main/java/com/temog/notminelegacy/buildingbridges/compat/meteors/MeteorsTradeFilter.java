package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;

/**
 * Strips the AE2 Fluix Researcher's sky stone, press and meteorite compass trades while the Meteors compat is
 * active, so those only come from Oh My Meteors impacts (the compass recipe is disabled in the meteors_ae2 pack).
 * Data-only gating: matches by registry id, no AE2 classes.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsTradeFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsTradeFilter.class);

    private static final ResourceLocation PROFESSION = new ResourceLocation("ae2", "fluix_researcher");
    private static final Set<ResourceLocation> STRIPPED_RESULTS = Set.of(
            new ResourceLocation("ae2", "sky_stone_block"),
            new ResourceLocation("ae2", "meteorite_compass"),
            new ResourceLocation("ae2", "calculation_processor_press"),
            new ResourceLocation("ae2", "engineering_processor_press"),
            new ResourceLocation("ae2", "logic_processor_press"),
            new ResourceLocation("ae2", "silicon_press"));

    private static boolean loggedOfferFailure;

    private MeteorsTradeFilter() {}

    @SubscribeEvent
    public static void onVillagerTrades(VillagerTradesEvent event) {
        try {
            if (!MeteorsCompatModule.isActive() || !MeteorsCompatConfig.stripFluixResearcherTrades()) {
                return;
            }
            if (!PROFESSION.equals(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(event.getType()))) {
                return;
            }
            int stripped = 0;
            for (List<VillagerTrades.ItemListing> listings : event.getTrades().values()) {
                int before = listings.size();
                listings.removeIf(MeteorsTradeFilter::sellsStrippedItem);
                stripped += before - listings.size();
            }
            LOGGER.info("[BuildingBridges] Meteors compat stripped {} Fluix Researcher trade listing(s)", stripped);
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat could not filter Fluix Researcher trades; leaving them", e);
        }
    }

    private static boolean sellsStrippedItem(VillagerTrades.ItemListing listing) {
        try {
            MerchantOffer offer = listing.getOffer(null, RandomSource.create());
            if (offer == null) {
                return false;
            }
            ItemStack result = offer.getResult();
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(result.getItem());
            return key != null && STRIPPED_RESULTS.contains(key);
        } catch (RuntimeException t) {
            if (!loggedOfferFailure) {
                loggedOfferFailure = true;
                LOGGER.debug("[BuildingBridges] Could not probe a Fluix Researcher trade listing; keeping it", t);
            }
            return false;
        }
    }
}
