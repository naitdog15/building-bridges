package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.forgespi.locating.IModFile;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Mounts the AE2 x Oh My Meteors data pack (SERVER_DATA) and its client pack (CLIENT_RESOURCES).
 * Both mount only when the config is enabled and EVERY required mod is loaded, and only when the
 * registry ids the packs themselves rely on exist (the two blocks below). The trade filter's item ids are
 * a separate, warn-only check: a renamed press can at worst make the trade filter strip less, so it must never
 * stop the data or resource packs from mounting. Success is recorded in MeteorsStatus as "registered" (the pack
 * was handed to the repository), not "loaded".
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MeteorsCompatPacks {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** A vanilla id that is always present once the registries are filled. Used to tell "empty" from "missing". */
    private static final ResourceLocation SENTINEL = new ResourceLocation("minecraft", "stone");

    /** Blocks the packs rely on (checked in the block registry). Missing ones skip the packs. */
    private static final List<ResourceLocation> REQUIRED_BLOCKS = List.of(
            new ResourceLocation("ae2", "mysterious_cube"),
            new ResourceLocation("ohmymeteors", "meteoric_rock"));

    /**
     * Items the trade filter strips (checked in the item registry). Only used for a warning: no pack file
     * names these ids, so a missing one never blocks a pack.
     */
    private static final List<ResourceLocation> TRADE_FILTER_ITEMS = List.of(
            new ResourceLocation("ae2", "sky_stone_block"),
            new ResourceLocation("ae2", "meteorite_compass"),
            new ResourceLocation("ae2", "calculation_processor_press"),
            new ResourceLocation("ae2", "engineering_processor_press"),
            new ResourceLocation("ae2", "logic_processor_press"),
            new ResourceLocation("ae2", "silicon_press"));

    private MeteorsCompatPacks() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        PackType type = event.getPackType();
        if (type != PackType.SERVER_DATA && type != PackType.CLIENT_RESOURCES) {
            return;
        }
        boolean server = type == PackType.SERVER_DATA;
        MeteorsCompatModule module = MeteorsCompatModule.IMPACTS;
        String state = null; // stays null while the required mods are absent, so nothing is logged for them
        try {
            if (server) {
                MeteorsStatus.serverPackRegistered = false;
            } else {
                MeteorsStatus.clientPackRegistered = false;
            }
            if (!module.allLoaded()) {
                LOGGER.debug("[BuildingBridges] Meteors compat skipped: {} not all loaded", module.requiredMods());
                return;
            }
            state = "inactive";
            MeteorsCompatModule.checkVersions();
            if (!MeteorsCompatConfig.isEnabled()) {
                state = "disabled by config";
                LOGGER.info("[BuildingBridges] Meteors compat '{}' disabled by config", module.id());
                return;
            }
            List<String> missing = missingRegistryIds();
            if (!missing.isEmpty()) {
                state = "skipped, missing ids";
                LOGGER.warn("[BuildingBridges] Meteors compat pack skipped ({}): missing registry ids {}", type, missing);
                return;
            }
            if (server) {
                warnMissingTradeItems();
            }
            String folder = server ? module.dataPackFolder() : module.clientPackFolder();
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
            Pack pack = Pack.readMetaAndCreate(
                    server ? module.packId() : module.clientPackId(),
                    Component.literal(server ? "Not Mine Legacy: Applied Energistics 2 x Oh My Meteors"
                            : "Not Mine Legacy: Applied Energistics 2 x Oh My Meteors (client look)"),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    type,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                state = "skipped, pack not found";
                LOGGER.warn("[BuildingBridges] Meteors compat pack '{}' not found in jar ({}) - skipping",
                        folder, resourcePath);
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            state = "active";
            if (server) {
                MeteorsStatus.serverPackRegistered = true;
            } else {
                MeteorsStatus.clientPackRegistered = true;
            }
            LOGGER.info("[BuildingBridges] Registered Meteors compat pack '{}' (ae2 {}, ohmymeteors {}) at TOP priority",
                    folder, MeteorsStatus.ae2Version, MeteorsStatus.ommVersion);
        } catch (Exception e) {
            state = "error";
            LOGGER.error("[BuildingBridges] Failed to register Meteors compat pack ({})", type, e);
        } finally {
            // The server data event fires on both sides (the client resource event only on the client), so the
            // summary is written once per server data event, after the client pack flag is normally set.
            if (server && state != null) {
                logSummary(state);
            }
        }
    }

    /**
     * Block ids the packs rely on that are not in the block registry. Returns an empty list when the registries do not look
     * filled yet (the vanilla sentinel is absent), so an early event can never cause a false skip.
     */
    private static List<String> missingRegistryIds() {
        List<String> missing = new ArrayList<>();
        try {
            if (!ForgeRegistries.BLOCKS.containsKey(SENTINEL) || !ForgeRegistries.ITEMS.containsKey(SENTINEL)) {
                LOGGER.debug("[BuildingBridges] Registries not filled yet; skipping Meteors compat id check");
                return missing;
            }
            for (ResourceLocation id : REQUIRED_BLOCKS) {
                if (!ForgeRegistries.BLOCKS.containsKey(id)) {
                    missing.add(id.toString());
                }
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat registry id check failed; mounting anyway", e);
            missing.clear();
        }
        return missing;
    }

    /** Warn-only: item ids the trade filter looks for that are not in the item registry (AE2 renamed something?). */
    private static void warnMissingTradeItems() {
        try {
            if (!ForgeRegistries.ITEMS.containsKey(SENTINEL)) {
                return;
            }
            List<String> missing = new ArrayList<>();
            for (ResourceLocation id : TRADE_FILTER_ITEMS) {
                if (!ForgeRegistries.ITEMS.containsKey(id)) {
                    missing.add(id.toString());
                }
            }
            if (!missing.isEmpty()) {
                LOGGER.warn("[BuildingBridges] Meteors compat trade filter looks for items that are not registered: {}. "
                        + "The packs still mount; the trade filter will simply strip fewer listings.", missing);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat trade item check failed; continuing", e);
        }
    }

    /** One line: state, versions, pin result, flag values, pack registration. */
    private static void logSummary(String state) {
        try {
            LOGGER.info("[BuildingBridges] Meteors compat summary: state={}, ae2={}, ohmymeteors={}, versionPin={} (pinned ae2 {}, ohmymeteors {}, ignoreVersionPin={}), "
                            + "flags[strip={}, skyStone={}, presses={}, compass={}, cleanVillagers={}, endGuard={}, planeSkyDust={}], "
                            + "packs[server={}, client={}]",
                    state, MeteorsStatus.ae2Version, MeteorsStatus.ommVersion,
                    MeteorsStatus.versionOk ? "ok" : "MISMATCH",
                    MeteorsCompatModule.PINNED_AE2, MeteorsCompatModule.PINNED_OMM, MeteorsCompatConfig.ignoreVersionPin(),
                    MeteorsCompatConfig.stripFluixResearcherTrades(), MeteorsCompatConfig.stripSkyStoneTrade(),
                    MeteorsCompatConfig.stripPressTrades(), MeteorsCompatConfig.stripCompassTrade(),
                    MeteorsCompatConfig.cleanExistingVillagers(), MeteorsCompatConfig.endGuardEnabled(),
                    MeteorsCompatConfig.blockPlaneSkyDust(),
                    MeteorsStatus.serverPackRegistered, MeteorsStatus.clientPackRegistered);
            LOGGER.info("[BuildingBridges] Meteors compat AE2 variant: enabled={}, chance={}%, sizes={}..{}, radius={}..{}, dimensions={}, "
                            + "craters={}, cube={}%, certusFloor={}, blast={}, maxChanges={}, requireGriefing={}, trail={} (every {} ticks), impactFx={}",
                    MeteorsCompatConfig.ae2VariantEnabled(), MeteorsCompatConfig.ae2VariantChancePercent(),
                    MeteorsCompatConfig.ae2VariantMinSize(), MeteorsCompatConfig.ae2VariantMaxSize(),
                    MeteorsCompatConfig.ae2VariantMinRadius(), MeteorsCompatConfig.ae2VariantMaxRadius(),
                    MeteorsCompatConfig.ae2VariantAllowedDimensions(), MeteorsCompatConfig.ae2VariantCraterWeights(),
                    MeteorsCompatConfig.ae2VariantCubeChancePercent(), MeteorsCompatConfig.ae2VariantCertusFloor(),
                    MeteorsCompatConfig.ae2VariantBlastPower(), MeteorsCompatConfig.ae2VariantMaxChanges(),
                    MeteorsCompatConfig.ae2VariantRequireMeteorGriefing(), MeteorsCompatConfig.ae2VariantTrailEnabled(),
                    MeteorsCompatConfig.ae2VariantTrailIntervalTicks(), MeteorsCompatConfig.ae2VariantImpactFxEnabled());
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not write the Meteors compat summary", e);
        }
    }
}
