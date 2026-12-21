package com.temog.notminelegacy.buildingbridges.compat.trims;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.forgespi.locating.IModFile;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Mounts the gated armor-trim bridge packs from {@code META-INF/resourcepacks/}, in the style of
 * {@code DunesCompatPacks}: each pack mounts only when its mods are loaded and its key is enabled in
 * {@link TrimBridgeConfig}; Position.TOP, PackSource.BUILT_IN; one pack failing never blocks others.
 * Names only mod ids, never optional-mod classes.
 *
 * <ul>
 *   <li>{@code trims_pattern_icons_client} (overdueoverhauls): per-pattern item-icon trim sprites
 *       {@code trims/items/<slot>_trim_<pattern>_<material>} for the trim icon reader, moved from
 *       Remnant Stars. Gate on the reader: Overdue Overhauls today (its handler, or its stub that
 *       installs the NML reader). Relax this gate if BB itself ever installs the NML reader.</li>
 *   <li>{@code trims_deep_aether_client} (deep_aether): REPORT F7a lang key.</li>
 *   <li>{@code trims_nf_data} (nekomasfixed): REPORT F7b jewel template in minecraft:trim_templates.</li>
 *   <li>{@code trims_ru_data} (regions_unexplored): REPORT F4, on by default since 2026-11-13.</li>
 *   <li>{@code trims_aether_data} (aether): valkyrie armour, valkyrie gloves and sentry boots in
 *       {@code minecraft:trimmable_armor} (Aether ships the valkyrie glove trim models but leaves the set untagged).</li>
 * </ul>
 * The former {@code trims_dunes_client} pack (REPORT F1, Dunes electrum in the blocks atlas) was removed
 * on 2026-11-12: the Dunes ships {@code thedunes_electrum.png} and declares electrum in both trim
 * atlases itself.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TrimBridgePacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> ACTIVE = new LinkedHashSet<>();

    private static final String OO_MODID = "overdueoverhauls";

    private record TrimPack(String folder, String configKey, PackType type, String title,
                            List<String> requiredMods, BooleanSupplier extraGate, String extraGateReason) {}

    private static final List<TrimPack> PACKS = List.of(
            new TrimPack("trims_pattern_icons_client", TrimBridgeConfig.PATTERN_ICONS, PackType.CLIENT_RESOURCES,
                    "Not Mine Legacy: per-pattern armor trim icons",
                    List.of(OO_MODID), () -> true, ""),
            new TrimPack("trims_deep_aether_client", TrimBridgeConfig.DEEP_AETHER_LANG, PackType.CLIENT_RESOURCES,
                    "Not Mine Legacy: Deep Aether trim names",
                    List.of("deep_aether"), () -> true, ""),
            new TrimPack("trims_nf_data", TrimBridgeConfig.NF_TEMPLATE_TAG, PackType.SERVER_DATA,
                    "Not Mine Legacy: Nekoma's Fixed trim template tag",
                    List.of("nekomasfixed"), () -> true, ""),
            new TrimPack("trims_ru_data", TrimBridgeConfig.RU_PRISMARITE, PackType.SERVER_DATA,
                    "Not Mine Legacy: Regions Unexplored trim material fix",
                    List.of("regions_unexplored"), () -> true, ""),
            new TrimPack("trims_aether_data", TrimBridgeConfig.AETHER_TRIMMABLE, PackType.SERVER_DATA,
                    "Not Mine Legacy: Aether valkyrie trims",
                    List.of("aether"), () -> true, "")
    );

    private TrimBridgePacks() {}

    /** Folders of packs that were mounted (both pack types). Unmodifiable snapshot. */
    public static synchronized Set<String> activePacks() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ACTIVE));
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        PackType type = event.getPackType();
        if (type != PackType.CLIENT_RESOURCES && type != PackType.SERVER_DATA) {
            return;
        }
        // Latch point: pack mounting happens once per boot, so the master is "active" for this JVM only if on now.
        BridgeLatches.record("armor-trims", TrimBridgeConfig.masterEnabled());
        for (TrimPack pack : PACKS) {
            if (pack.type() != type) {
                continue;
            }
            try {
                String missing = firstMissingMod(pack.requiredMods());
                if (missing != null) {
                    LOGGER.debug("[BuildingBridges] Trim pack '{}' skipped: {} not loaded", pack.folder(), missing);
                    continue;
                }
                if (!TrimBridgeConfig.isEnabled(pack.configKey())) {
                    LOGGER.info("[BuildingBridges] Trim pack '{}' disabled by config ({}.enabled)",
                            pack.folder(), pack.configKey());
                    continue;
                }
                if (!pack.extraGate().getAsBoolean()) {
                    LOGGER.info("[BuildingBridges] Trim pack '{}' skipped: {}", pack.folder(), pack.extraGateReason());
                    continue;
                }

                IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
                Path resourcePath = modFile.findResource("META-INF", "resourcepacks", pack.folder());
                Pack mounted = Pack.readMetaAndCreate(
                        "buildingbridges/" + pack.folder(),
                        Component.literal(pack.title()),
                        true,
                        id -> new PathPackResources(id, resourcePath, true),
                        type,
                        Pack.Position.TOP,
                        PackSource.BUILT_IN
                );
                if (mounted == null) {
                    LOGGER.warn("[BuildingBridges] Trim pack '{}' not found in jar ({}) - skipping",
                            pack.folder(), resourcePath);
                    continue;
                }
                event.addRepositorySource(consumer -> consumer.accept(mounted));
                synchronized (TrimBridgePacks.class) {
                    ACTIVE.add(pack.folder());
                }
                LOGGER.info("[BuildingBridges] Registered trim pack '{}' ({}) at TOP priority", pack.folder(), type);
            } catch (Exception e) {
                LOGGER.error("[BuildingBridges] Failed to register trim pack '{}'", pack.folder(), e);
            }
        }
    }

    private static String firstMissingMod(List<String> modids) {
        for (String modid : modids) {
            if (!ModList.get().isLoaded(modid)) {
                return modid;
            }
        }
        return null;
    }
}
