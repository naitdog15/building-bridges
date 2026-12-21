package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Mounts the additive Dunes cross-compat data packs (SERVER_DATA only). Each module is mounted
 * only when The Dunes and the foreign mod are loaded, the module is enabled in config, and the
 * foreign mod's version matches the pinned version. One module failing never blocks the others.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class DunesCompatPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> ACTIVE = new LinkedHashSet<>();

    private static final String[] VB_BLOCKS = {"sulfur", "cinnabar", "sulfur_wall", "sulfur_bricks",
            "chiseled_sulfur", "polished_sulfur", "sulfur_brick_wall", "sulfur_brick_slab", "cinnabar_bricks",
            "potent_sulfur", "sulfur_spike"};

    private DunesCompatPacks() {}

    /** Ids of modules whose pack was mounted. Unmodifiable snapshot view. */
    public static synchronized Set<String> activeModules() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(ACTIVE));
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        // Latch point: pack mounting happens once per boot, so the master is "active" for this JVM only if on now.
        BridgeLatches.record("dunes-compat", DunesCompatConfig.masterEnabled());
        if (event.getPackType() == PackType.CLIENT_RESOURCES) {
            mountClientPacks(event);
            return;
        }
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        if (!ModList.get().isLoaded(DunesCompatModule.DUNES_MODID)) {
            LOGGER.debug("[BuildingBridges] The Dunes not loaded - Dunes compat packs skipped");
            return;
        }

        for (DunesCompatModule module : DunesCompatModule.ALL) {
            try {
                if (!ModList.get().isLoaded(module.modid())) {
                    LOGGER.info("[BuildingBridges] Dunes compat '{}' skipped: {} not loaded",
                            module.id(), module.modid());
                    continue;
                }
                if (!DunesCompatConfig.isEnabled(module.id())) {
                    LOGGER.info("[BuildingBridges] Dunes compat '{}' disabled by config", module.id());
                    continue;
                }
                String version = ModList.get().getModContainerById(module.modid())
                        .map(c -> c.getModInfo().getVersion().toString())
                        .orElse("unknown");
                if (!module.versionMatches(version)) {
                    LOGGER.warn("[BuildingBridges] Dunes compat '{}' skipped: {} version {} != pinned {}",
                            module.id(), module.modid(), version, module.pinnedVersion());
                    continue;
                }

                if ("vb".equals(module.id())) {
                    List<String> missing = new ArrayList<>();
                    for (String b : VB_BLOCKS) {
                        if (!ForgeRegistries.BLOCKS.containsKey(new ResourceLocation("minecraft", b))) missing.add(b);
                    }
                    if (!ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation("minecraft", "sulfur_cube"))) {
                        missing.add("sulfur_cube(entity)");
                    }
                    // W4: the pack's rooted spring uses the Dunes placement modifier thedunes:sulfur_anchor_lattice; an older Dunes jar
                    // without it would fail the placed-feature decode, so skip the whole pack instead (UNVERIFIED: registry is filled here).
                    if (!BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.containsKey(new ResourceLocation("thedunes", "sulfur_anchor_lattice"))) {
                        missing.add("thedunes:sulfur_anchor_lattice(placement_modifier)");
                    }
                    if (!missing.isEmpty()) {
                        LOGGER.warn("[BuildingBridges] Dunes compat 'vb' skipped: missing registry ids {}", missing);
                        continue;
                    }
                }

                IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
                Path resourcePath = modFile.findResource("META-INF", "resourcepacks", module.packFolder());
                Pack.ResourcesSupplier supplier = id -> new PathPackResources(id, resourcePath, true);

                Pack pack = Pack.readMetaAndCreate(
                        module.packId(),
                        module.title(),
                        true,
                        supplier,
                        PackType.SERVER_DATA,
                        Pack.Position.TOP,
                        PackSource.BUILT_IN
                );
                if (pack == null) {
                    LOGGER.warn("[BuildingBridges] Dunes compat pack '{}' not found in jar ({}) - skipping",
                            module.id(), resourcePath);
                    continue;
                }

                event.addRepositorySource(consumer -> consumer.accept(pack));
                synchronized (DunesCompatPacks.class) {
                    ACTIVE.add(module.id());
                    if ("dnl".equals(module.id())) DunesTempleSpaceGuard.arm();
                    DunesMonsoonReserveGuard.arm();
                }
                if ("vb".equals(module.id())) LOGGER.info("[BuildingBridges] dunes_vb mounted");
                if ("coy".equals(module.id())) mountCoyPlacement(event, modFile);
                LOGGER.info("[BuildingBridges] Registered Dunes compat pack '{}' ({} {}) at TOP priority",
                        module.id(), module.modid(), version);
            } catch (Exception e) {
                LOGGER.error("[BuildingBridges] Failed to register Dunes compat module '{}'", module.id(), e);
            }
        }
        mountSpawnPacks(event);
    }

    /**
     * Natural monster spawns for the Dunes biomes (BB biome modifiers), two independent exclusive pairs.
     * Desert biomes: dunes_vb_spawns (Parched) mounts only when the vb module pack mounted AND minecraft:parched
     * is registered; otherwise dunes_spawns_fallback (plain skeletons). Monsoon Basin: dunes_ntrials_spawns
     * (ntrials:bogged) mounts only when the ntrials module pack mounted AND ntrials:bogged is registered;
     * otherwise dunes_monsoon_skel (plain skeleton). VB has no Bogged, so the pairs do not depend
     * on each other. spawns.enabled=false suppresses all of them. Entity ids referenced by a biome modifier
     * must exist at load, hence the registry checks.
     */
    private static void mountSpawnPacks(AddPackFindersEvent event) {
        try {
            if (!DunesCompatConfig.isEnabled("spawns")) {
                LOGGER.info("[BuildingBridges] Dunes natural spawn packs disabled by config (spawns.enabled=false)");
                return;
            }
            boolean vb;
            boolean nt;
            synchronized (DunesCompatPacks.class) {
                vb = ACTIVE.contains("vb");
                nt = ACTIVE.contains("ntrials");
            }
            if (vb && !ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation("minecraft", "parched"))) {
                LOGGER.warn("[BuildingBridges] dunes_vb_spawns skipped: minecraft:parched not registered; using fallback");
                vb = false;
            }
            if (nt && !ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation("ntrials", "bogged"))) {
                LOGGER.warn("[BuildingBridges] dunes_ntrials_spawns skipped: ntrials:bogged not registered; using fallback");
                nt = false;
            }
            mountSpawnPack(event, vb ? "dunes_vb_spawns" : "dunes_spawns_fallback",
                    vb ? "Not Mine Legacy: Dunes natural spawns (Vanilla Backport)"
                            : "Not Mine Legacy: Dunes natural spawns (skeleton fallback)",
                    vb ? "vb_spawns" : "spawns_fallback");
            mountSpawnPack(event, nt ? "dunes_ntrials_spawns" : "dunes_monsoon_skel",
                    nt ? "Not Mine Legacy: Dunes Monsoon Basin spawns (New Trails Bogged)"
                            : "Not Mine Legacy: Dunes Monsoon Basin spawns (skeleton fallback)",
                    nt ? "ntrials_spawns" : "monsoon_skeleton_fallback");
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Dunes spawn pack", e);
        }
    }

    private static void mountSpawnPack(AddPackFindersEvent event, String folder, String title, String activeKey) {
        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + folder,
                    Component.literal(title),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    PackType.SERVER_DATA,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Dunes spawn pack '{}' not found in jar - skipping", folder);
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            synchronized (DunesCompatPacks.class) {
                ACTIVE.add(activeKey);
            }
            LOGGER.info("[BuildingBridges] Registered Dunes spawn pack '{}'", folder);
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Dunes spawn pack '{}'", folder, e);
        }
    }

    /**
     * Gated client-look pack for Call of Yucatan (Dunes monsoon leaves / palm chest look; placeholder art).
     * Same gates as the coy data module: Dunes + CoY loaded, config enabled, CoY version matches the pin.
     * Assets only, so it never touches ACTIVE (which tracks data modules).
     */
    /** Module id to client-resource pack folder. Add a module here when it gets a client look pack. */
    private static final java.util.Map<String, String> CLIENT_FOLDERS = java.util.Map.of("coy", "dunes_coy_client", "dnl", "dunes_dnl_client");

    private static void mountClientPacks(AddPackFindersEvent event) {
        if (!ModList.get().isLoaded(DunesCompatModule.DUNES_MODID)) return;
        for (DunesCompatModule module : DunesCompatModule.ALL) {
            String folder = CLIENT_FOLDERS.get(module.id());
            if (folder == null) continue;
            try {
                if (!ModList.get().isLoaded(module.modid()) || !DunesCompatConfig.isEnabled(module.id())) continue;
                String version = ModList.get().getModContainerById(module.modid())
                        .map(c -> c.getModInfo().getVersion().toString()).orElse("unknown");
                if (!module.versionMatches(version)) continue;
                IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
                Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
                Pack pack = Pack.readMetaAndCreate(
                        "buildingbridges/" + folder,
                        Component.literal("Not Mine Legacy: Dunes x " + module.modid() + " (client look)"),
                        true,
                        id -> new PathPackResources(id, resourcePath, true),
                        PackType.CLIENT_RESOURCES,
                        Pack.Position.TOP,
                        PackSource.BUILT_IN
                );
                if (pack == null) {
                    LOGGER.warn("[BuildingBridges] Dunes compat client pack '{}' not found in jar - skipping", folder);
                    continue;
                }
                event.addRepositorySource(consumer -> consumer.accept(pack));
                LOGGER.info("[BuildingBridges] Registered Dunes compat client pack '{}'", folder);
            } catch (Exception e) {
                LOGGER.error("[BuildingBridges] Failed to register Dunes compat client pack '{}'", folder, e);
            }
        }
    }

    /**
     * Overgrown temple placement, mutually exclusive sub-packs (contract: bigpass/w5/bb-contract/README.md).
     * When The Dunes registers the {@code thedunes:monsoon_slot} placement type, the temple uses the three
     * Monsoon bowl slots (dunes_coy_slots); otherwise the plain random spread over monsoon_basin
     * (dunes_coy_spread). An unknown placement type is a hard decode error, so the slot sets must never
     * mount without it.
     */
    private static void mountCoyPlacement(AddPackFindersEvent event, IModFile modFile) {
        boolean slots = BuiltInRegistries.STRUCTURE_PLACEMENT.containsKey(MONSOON_SLOT);
        String folder = slots ? "dunes_coy_slots" : "dunes_coy_spread";
        try {
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", folder);
            Pack pack = Pack.readMetaAndCreate(
                    "buildingbridges/" + folder,
                    Component.literal(slots ? "Not Mine Legacy: Dunes x Call of Yucatan (Monsoon slots)"
                            : "Not Mine Legacy: Dunes x Call of Yucatan (spread placement)"),
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    PackType.SERVER_DATA,
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Dunes compat sub-pack '{}' not found in jar - skipping", folder);
                return;
            }
            event.addRepositorySource(consumer -> consumer.accept(pack));
            synchronized (DunesCompatPacks.class) {
                ACTIVE.add(slots ? "coy_slots" : "coy_spread");
            }
            LOGGER.info("[BuildingBridges] Registered Dunes compat sub-pack '{}'", folder);
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Dunes compat sub-pack '{}'", folder, e);
        }
    }

    private static final ResourceLocation MONSOON_SLOT = new ResourceLocation("thedunes", "monsoon_slot");
}
