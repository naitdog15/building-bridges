package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Strips the AE2 Fluix Researcher's sky stone, press and meteorite compass trades while the Meteors compat is
 * active, so sky stone and the presses come from Oh My Meteors impacts instead. The meteorite compass is not
 * replaced by anything: its crafting recipe is disabled in the meteors_ae2 pack and its trade is removed here, so
 * it is simply unobtainable. Each of the three groups has its own switch under the master switch
 * (see MeteorsCompatConfig).
 *
 * Two entry points:
 * - VillagerTradesEvent: edits the trade lists AE2 registered, before any villager rolls offers from them.
 * - PlayerInteractEvent.EntityInteract: cleans the offers of Fluix Researchers that already exist (old villagers,
 *   cured zombie villagers), right before the trade screen would open.
 *
 * Data-only gating: matches by registry id and by listing class name, no AE2 classes. Nothing happens unless the
 * server data pack was actually registered, so a failed pack mount cannot remove trades while the compass recipe
 * is still live.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsTradeFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsTradeFilter.class);

    private static final ResourceLocation PROFESSION = new ResourceLocation("ae2", "fluix_researcher");

    private static final ResourceLocation SKY_STONE = new ResourceLocation("ae2", "sky_stone_block");
    private static final ResourceLocation COMPASS = new ResourceLocation("ae2", "meteorite_compass");
    private static final List<ResourceLocation> PRESSES = List.of(
            new ResourceLocation("ae2", "calculation_processor_press"),
            new ResourceLocation("ae2", "engineering_processor_press"),
            new ResourceLocation("ae2", "logic_processor_press"),
            new ResourceLocation("ae2", "silicon_press"));

    /**
     * Listing classes whose getOffer ignores the trader argument, so one probe with a null trader is exact.
     * Compared by name so this class never loads anything it does not already know about.
     */
    private static final Set<String> TRADER_FREE_LISTINGS = Set.of(
            "net.minecraft.world.entity.npc.VillagerTrades$ItemsForEmeralds",
            "net.minecraft.world.entity.npc.VillagerTrades$EmeraldForItems",
            "net.minecraftforge.common.BasicItemListing");

    /** Class names already warned about, so each odd listing class is reported once. */
    private static final Set<String> WARNED_CLASSES = ConcurrentHashMap.newKeySet();

    private static volatile boolean loggedUnregisteredPack;
    private static volatile int lastWarnedCount = -1;

    private MeteorsTradeFilter() {}

    /** The result ids to remove right now, built from the master switch and the three sub-switches. */
    private static Set<ResourceLocation> strippedIds() {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        if (!MeteorsCompatConfig.stripFluixResearcherTrades()) {
            return ids;
        }
        if (MeteorsCompatConfig.stripSkyStoneTrade()) {
            ids.add(SKY_STONE);
        }
        if (MeteorsCompatConfig.stripCompassTrade()) {
            ids.add(COMPASS);
        }
        if (MeteorsCompatConfig.stripPressTrades()) {
            ids.addAll(PRESSES);
        }
        return ids;
    }

    /** How many listings AE2 15.4.11 registers for the given set of ids (sky stone 1, compass 1, presses 4). */
    private static int expectedCount(Set<ResourceLocation> ids) {
        int n = 0;
        if (ids.contains(SKY_STONE)) {
            n++;
        }
        if (ids.contains(COMPASS)) {
            n++;
        }
        for (ResourceLocation press : PRESSES) {
            if (ids.contains(press)) {
                n++;
            }
        }
        return n;
    }

    /** How many Fluix Researcher listings the current config should strip on AE2 15.4.11 (0 when stripping is off). */
    public static int expectedStrippedCount() {
        return expectedCount(strippedIds());
    }

    /** True when the filter may touch trades: module active and the server pack really registered. */
    private static boolean mayStrip() {
        if (!MeteorsCompatModule.isActive()) {
            return false;
        }
        if (!MeteorsStatus.serverPackRegistered) {
            if (!loggedUnregisteredPack) {
                loggedUnregisteredPack = true;
                LOGGER.warn("[BuildingBridges] Meteors compat is active but its server data pack was not registered; "
                        + "leaving Fluix Researcher trades alone so the compass recipe and the trades stay consistent");
            }
            return false;
        }
        return true;
    }

    private static boolean isStripped(MerchantOffer offer, Set<ResourceLocation> ids) {
        if (offer == null) {
            return false;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(offer.getResult().getItem());
        return key != null && ids.contains(key);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onVillagerTrades(VillagerTradesEvent event) {
        try {
            if (!MeteorsCompatModule.isActive()) {
                return;
            }
            if (!PROFESSION.equals(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(event.getType()))) {
                return;
            }
            Set<ResourceLocation> ids = strippedIds();
            if (ids.isEmpty() || !mayStrip()) {
                return;
            }

            // Build every new list first, then swap them in one short loop. Building is where the probing
            // (and any exception) happens; the swap only clears and refills, so a failure while building leaves
            // every trade list untouched. (A list that cannot be modified would still fail inside the swap.)
            List<List<VillagerTrades.ItemListing>> targets = new ArrayList<>();
            List<List<VillagerTrades.ItemListing>> replacements = new ArrayList<>();
            Set<String> classesSeen = new LinkedHashSet<>();
            int stripped = 0;
            for (List<VillagerTrades.ItemListing> listings : event.getTrades().values()) {
                List<VillagerTrades.ItemListing> kept = new ArrayList<>(listings.size());
                for (VillagerTrades.ItemListing listing : listings) {
                    classesSeen.add(listing.getClass().getName());
                    if (listing instanceof FilteringListing) {
                        kept.add(listing);
                    } else if (TRADER_FREE_LISTINGS.contains(listing.getClass().getName())) {
                        if (probeSellsStripped(listing, ids)) {
                            stripped++;
                        } else {
                            kept.add(listing);
                        }
                    } else {
                        warnUnknownClass(listing.getClass().getName());
                        kept.add(new FilteringListing(listing, ids));
                    }
                }
                targets.add(listings);
                replacements.add(kept);
            }
            for (int i = 0; i < targets.size(); i++) {
                List<VillagerTrades.ItemListing> target = targets.get(i);
                List<VillagerTrades.ItemListing> kept = replacements.get(i);
                target.clear();
                target.addAll(kept);
            }

            int expected = expectedCount(ids);
            if (stripped > 0 || MeteorsStatus.strippedListings == 0) {
                MeteorsStatus.strippedListings = stripped;
            }
            LOGGER.info("[BuildingBridges] Meteors compat stripped {} Fluix Researcher trade listing(s) (expected {})",
                    stripped, expected);
            boolean laterPassAlreadyStripped = stripped == 0 && MeteorsStatus.strippedListings > 0;
            if (stripped != expected && !laterPassAlreadyStripped && lastWarnedCount != stripped) {
                lastWarnedCount = stripped;
                LOGGER.warn("[BuildingBridges] Meteors compat stripped {} Fluix Researcher listing(s) but expected {} "
                                + "(AE2 15.4.11: sky stone 1, compass 1, presses 4). Either AE2 changed, another mod "
                                + "changed the list first, or this event ran before AE2 registered its trades. "
                                + "Listing classes seen: {}",
                        stripped, expected, classesSeen);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat could not filter Fluix Researcher trades; leaving them", e);
        }
    }

    /**
     * Cleans a Fluix Researcher that already exists. Runs on the server, before the villager's own interaction
     * opens the trade screen. Deliberately not done on entity join: that would force every villager to roll offers
     * the moment it loads.
     */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        try {
            if (event.getLevel().isClientSide() || !(event.getTarget() instanceof Villager villager)) {
                return;
            }
            if (!MeteorsCompatConfig.cleanExistingVillagers()) {
                return;
            }
            VillagerProfession profession = villager.getVillagerData().getProfession();
            if (!PROFESSION.equals(ForgeRegistries.VILLAGER_PROFESSIONS.getKey(profession))) {
                return;
            }
            Set<ResourceLocation> ids = strippedIds();
            if (ids.isEmpty() || !mayStrip()) {
                return;
            }
            // A baby cannot trade, and another player's open trade screen must not have its list change under it.
            if (villager.isBaby() || villager.getTradingPlayer() != null) {
                return;
            }
            int removed = cleanOffers(villager, ids);
            if (removed > 0) {
                int total = MeteorsStatus.villagersCleaned.incrementAndGet();
                LOGGER.info("[BuildingBridges] Meteors compat removed {} stripped offer(s) from an existing Fluix Researcher "
                        + "({} villager(s) cleaned so far)", removed, total);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat could not clean an existing Fluix Researcher; leaving it", e);
        }
    }

    /** Removes the stripped offers from this villager and returns how many were removed. */
    private static int cleanOffers(Villager villager, Set<ResourceLocation> ids) {
        MerchantOffers offers = villager.getOffers();
        int before = offers.size();
        offers.removeIf(offer -> isStripped(offer, ids));
        return before - offers.size();
    }

    /** One probe of a listing that ignores the trader. Failures keep the listing and warn once per class. */
    private static boolean probeSellsStripped(VillagerTrades.ItemListing listing, Set<ResourceLocation> ids) {
        try {
            return isStripped(listing.getOffer(null, RandomSource.create()), ids);
        } catch (RuntimeException e) {
            String name = listing.getClass().getName();
            if (WARNED_CLASSES.add("probe:" + name)) {
                LOGGER.warn("[BuildingBridges] Could not probe Fluix Researcher trade listing class {}; keeping it", name, e);
            }
            return false;
        }
    }

    private static void warnUnknownClass(String name) {
        if (WARNED_CLASSES.add("unknown:" + name)) {
            LOGGER.warn("[BuildingBridges] Fluix Researcher trade listing class {} is not a known trader-free listing; "
                    + "it is wrapped and filtered when a villager actually rolls it", name);
        }
    }

    /**
     * Wraps a listing of an unknown class. It calls the real listing with the real villager when the offer is
     * built and returns null if the result is stripped (vanilla skips null offers). The real listing is never
     * called with a null trader.
     */
    private static final class FilteringListing implements VillagerTrades.ItemListing {
        private final VillagerTrades.ItemListing delegate;
        /** The ids to strip, captured once when the trade event wrapped this listing (config is cached for the session). */
        private final Set<ResourceLocation> ids;

        private FilteringListing(VillagerTrades.ItemListing delegate, Set<ResourceLocation> ids) {
            this.delegate = delegate;
            this.ids = ids;
        }

        @Override
        public MerchantOffer getOffer(Entity trader, RandomSource random) {
            MerchantOffer offer = delegate.getOffer(trader, random);
            if (offer == null) {
                return null;
            }
            try {
                if (MeteorsStatus.serverPackRegistered && isStripped(offer, ids)) {
                    return null;
                }
            } catch (RuntimeException e) {
                if (WARNED_CLASSES.add("filter:" + delegate.getClass().getName())) {
                    LOGGER.warn("[BuildingBridges] Could not check an offer from {}; keeping it",
                            delegate.getClass().getName(), e);
                }
            }
            return offer;
        }
    }
}
