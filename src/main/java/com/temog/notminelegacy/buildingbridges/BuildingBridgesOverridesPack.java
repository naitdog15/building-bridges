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
 * Registers a built-in resource/data pack at TOP priority so our cross-mod
 * overrides (firefly goo reskin, loot tables, lang) always win against
 * twilightforest's and naturalist's own resources. Forge's default mod
 * resource ordering depends on mod load order, which is fragile across
 * multi-mod jars; this explicit registration sidesteps that.
 *
 * <p>Mounted ONLY when Naturalist and Twilight Forest are both loaded
 * ({@link FireflyBridgeCompat#isCoreBlanketLinked()}), because every override here presumes both:
 * the twilightforest firefly loot tables drop {@code naturalist:glow_goop}, and the biome tags are
 * {@code replace: true} lists of {@code twilightforest:*} biomes that, without Twilight Forest,
 * would replace Naturalist's and Vanilla Backport's own tags with unresolvable ones. With either
 * mod missing the pack is not contributed at all.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BuildingBridgesOverridesPack {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACK_ID = "buildingbridges/firefly_overrides";
    private static final Component PACK_TITLE =
            Component.literal("Not Mine Legacy: Firefly Overrides");

    private BuildingBridgesOverridesPack() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (!FireflyBridgeCompat.isCoreBlanketLinked()) {
            // Naturalist or TwilightForest missing: leave each mod's own firefly content, loot and
            // biome tags completely untouched by not contributing this pack at all.
            return;
        }

        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource("META-INF", "resourcepacks", "firefly_overrides");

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
            // the cause — so drop out here instead, matching BuildingBridges.onAddPackFinders.
            if (pack == null) {
                LOGGER.warn("[BuildingBridges] Firefly override pack not found in jar ({}) — skipping for {}",
                        resourcePath, event.getPackType());
                return;
            }

            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Registered firefly override pack at TOP priority for {}",
                    event.getPackType());
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register firefly override pack", e);
        }
    }
}
