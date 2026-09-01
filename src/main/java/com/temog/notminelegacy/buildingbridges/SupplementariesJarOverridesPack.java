package com.temog.notminelegacy.buildingbridges;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackResources;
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
 * Registers a built-in resource/data pack, mounted ONLY when the full Naturalist + TwilightForest +
 * Supplementaries jar bridge is linked ({@link FireflyBridgeCompat#canUseSupplementariesFireflyJarCapture()}),
 * for the twilightforest firefly_jar/cicada_jar overrides that reference supplementaries:jar
 * textures and items (block models, the cicada_jar crafting recipe, and its unlock advancement).
 *
 * <p>These overrides used to ship as plain resources under src/main/resources, which apply
 * unconditionally regardless of which of the three bridge mods are installed. That broke
 * twilightforest's own stock firefly_jar/cicada_jar content whenever the trio wasn't complete: the
 * plain model overrides referenced missing supplementaries:block/jar_* textures, and the plain
 * cicada_jar recipe/advancement referenced the nonexistent supplementaries:jar item, producing a
 * hard advancement parse error. This bridge is Naturalist+TwilightForest+Supplementaries or nothing
 * — e.g. TwilightForest+Supplementaries without Naturalist must NOT reskin TF's jars either, same as
 * Supplementaries-absent. Gating the whole override behind this conditional pack (mirroring
 * {@link BuildingBridgesOverridesPack}'s TOP-priority mounting, but skipped entirely unless all
 * three mods are present) restores twilightforest's untouched stock behavior otherwise, while
 * keeping today's three-mods-present behavior byte-for-byte identical.
 *
 * <p>Deliberately covers BOTH CLIENT_RESOURCES and SERVER_DATA the same way
 * {@link BuildingBridgesOverridesPack} does: this handler is not filtered by
 * {@link AddPackFindersEvent#getPackType()}, so the same on-disk pack directory (which contains
 * both an assets/ and a data/ tree) is mounted for each pack type the event fires for.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SupplementariesJarOverridesPack {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACK_ID = "buildingbridges/supplementaries_jar_overrides";
    private static final Component PACK_TITLE =
            Component.literal("Not Mine Legacy: Supplementaries Jar Overrides");

    private SupplementariesJarOverridesPack() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (!FireflyBridgeCompat.canUseSupplementariesFireflyJarCapture()) {
            // Naturalist, TwilightForest or Supplementaries missing: leave twilightforest's own
            // firefly_jar/cicada_jar models, recipe and advancement completely untouched by not
            // contributing this pack at all.
            return;
        }

        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource(
                    "META-INF", "resourcepacks", "supplementaries_jar_overrides");

            Pack.ResourcesSupplier supplier =
                    id -> new PathPackResources(id, resourcePath, true);

            Pack pack = Pack.readMetaAndCreate(
                    PACK_ID,
                    PACK_TITLE,
                    true,
                    supplier,
                    event.getPackType(),
                    Pack.Position.TOP,
                    PackSource.BUILT_IN
            );

            // readMetaAndCreate returns null when the pack path or its pack.mcmeta is missing
            // (Pack.readPackInfo logs "Missing metadata in pack" and yields no Info). Accepting a
            // null Pack into the repository NPEs later, at pack-repository build time, far from
            // the cause — so drop out here instead, matching BuildingBridgesOverridesPack.
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Supplementaries jar override pack not found in jar ({}) — skipping for {}",
                        resourcePath, event.getPackType());
                return;
            }

            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Registered Supplementaries jar override pack at TOP priority for {}",
                    event.getPackType());
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Supplementaries jar override pack", e);
        }
    }
}
