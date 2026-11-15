package com.temog.notminelegacy.buildingbridges;

import com.mojang.logging.LogUtils;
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

/**
 * Registers the built-in CLIENT resource pack {@code META-INF/resourcepacks/cac_tiny_takeover} at TOP priority,
 * mounted only when Critters and Companions ({@code crittersandcompanions}) is loaded.
 *
 * <p><b>What it is for.</b> The Tiny Takeover baby models of the five CAC mobs with a sleep cycle
 * (ferret, otter, red panda, shima enaga, snail) are served from this pack UNDER THE
 * {@code crittersandcompanions} NAMESPACE, at CAC's own baby paths:
 * <ul>
 *   <li>{@code assets/crittersandcompanions/geo/entity/baby_<mob>.geo.json}</li>
 *   <li>{@code assets/crittersandcompanions/animations/entity/baby_<mob>.animation.json}</li>
 *   <li>{@code assets/crittersandcompanions/textures/entity/baby_*.png}</li>
 * </ul>
 * Those exact paths matter: CAC's {@code AgingGeoModel} requests them for any baby, the closed-eyes layer derives
 * its overlay name from the baby texture file name, and the snail dye factory reads
 * {@code crittersandcompanions:geo/entity/baby_snail.geo.json} and {@code baby_snail.png} directly. The pack ships
 * the Tiny Takeover baby geo, native baby animation files and textures of the five mobs (ferret incl. its
 * tamed collar overlays, otter, red panda, shima enaga, snail incl. Gary); further files dropped under
 * {@code assets/crittersandcompanions/} are picked up with no further Java.
 * Building Bridges' own files for the babies (sleep clip file, {@code baby_*_eyes_closed.png}) stay in the normal
 * {@code buildingbridges} namespace, in the mod's regular {@code assets/}; see HANDOVER-SLEEP-BUILD.md.
 *
 * <p><b>Why a TOP pack beats the CAC jar.</b> Forge mounts every mod jar as its own resource pack at
 * {@code Pack.Position.BOTTOM} (ClientModLoader.clientPackFinder), while this pack is {@code required = true} at
 * {@code Pack.Position.TOP} (the same call shape as {@link BuildingBridgesOverridesPack}). In the resource manager
 * the LAST pack wins for a single file ({@code FallbackResourceManager.getResource} walks the packs back to front)
 * and also for a listing ({@code listResources} lets a later pack overwrite an earlier one); GeckoLib 4.8.2 loads
 * geo and animation files through exactly that manager ({@code GeckoLibCache.loadResources} lists, then
 * {@code FileLoader.getFileContents} calls {@code getResourceOrThrow}). The mod load order and the
 * {@code mods.toml} {@code ordering} fields therefore play no role, which is why Building Bridges declares no
 * dependency entry for CAC. UNVERIFIED-F: all Forge/Minecraft internals named here were read in the mapped source
 * under _reference/upstream/forge-1.20.1-mapped-src, not observed in a running game. The pack is required but NOT
 * position-fixed ({@code Pack.readMetaAndCreate} passes fixedPosition=false), so a player could still move a
 * resource pack of their own above it through the pack screen; a user pack that replaces the baby geo would leave
 * Building Bridges' baby sleep clips posed for a different rig.
 *
 * <p><b>Always on, no config gate.</b> {@code AddPackFindersEvent} for client resources is posted right after
 * {@code gatherAndInitializeMods} (ClientModLoader.begin), but Forge loads the COMMON/CLIENT config specs in the
 * later CONFIG_LOAD state (ModStateProvider), so a {@code ForgeConfigSpec} value (for example a
 * {@code [sleep] tinyTakeoverBabies} key) cannot be read here: {@code ConfigValue.get()} would throw. Other Building
 * Bridges packs that need a switch at this point use a plain properties file instead
 * ({@code DunesCompatConfig}, {@code MeteorsCompatConfig}); this one is deliberately unconditional. Do not add a spec key that pretends to gate it.
 *
 * <p>Client resources only: nothing here is read by a dedicated server, which never receives this event type.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CacTinyTakeoverOverridesPack {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CAC_MODID = "crittersandcompanions";
    private static final String FOLDER = "cac_tiny_takeover";
    private static final String PACK_ID = "buildingbridges/" + FOLDER;
    private static final Component PACK_TITLE =
            Component.literal("Not Mine Legacy: Critters and Companions Tiny Takeover babies");

    /** True once the pack was handed to the repository; the baby sleep clips are authored for ITS rigs only. */
    private static volatile boolean registered;

    private CacTinyTakeoverOverridesPack() {}

    /** Whether the Tiny Takeover baby pack was registered (false without CAC, or if the pack was not found). */
    public static boolean isRegistered() {
        return registered;
    }

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }
        if (!ModList.get().isLoaded(CAC_MODID)) {
            // Without Critters and Companions there is nothing to override: contribute no pack at all.
            return;
        }

        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", FOLDER);

            Pack pack = Pack.readMetaAndCreate(
                    PACK_ID,
                    PACK_TITLE,
                    true,
                    id -> new PathPackResources(id, resourcePath, true),
                    event.getPackType(),
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );

            // readMetaAndCreate returns null when the pack path or its pack.mcmeta is missing; accepting a
            // null Pack would NPE later at pack-repository build time, far from the cause.
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] CAC Tiny Takeover baby pack not found in jar ({}) - skipping",
                        resourcePath);
                return;
            }

            event.addRepositorySource(consumer -> consumer.accept(pack));
            registered = true;
            LOGGER.info("[BuildingBridges] Registered CAC Tiny Takeover baby pack at TOP priority");
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register CAC Tiny Takeover baby pack", e);
        }
    }
}
