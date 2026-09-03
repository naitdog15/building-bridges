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
 * Registers a built-in DATA pack at TOP priority overriding ten of Quark's thirteen
 * hollow-log recipes with {@code "conditions": [{"type":"forge:false"}]}, so the four-log-ring
 * shape stops producing a Quark hollow log for every wood NF also covers. That is the whole of
 * this pack's job: with Nekoma's Fixed installed its hollow logs are the pack's hollow logs, and a
 * second craftable source for the same ten woods would put a differently-behaving block behind the
 * same recipe shape. The Nekoma's Fixed side gets no replacement recipe -- by design, because NF's
 * hollow logs are not a crafted block at all: they are obtained by letting termites hollow a log,
 * by finding one in worldgen, or from the creative tabs. The one exception is
 * {@code nekomasfixed:hollow_bamboo_block}: {@code minecraft:bamboo_block} is not in
 * {@code #minecraft:logs}, so no termite and no generator can ever reach it, and it keeps the single
 * four-log-ring recipe at {@code data/buildingbridges/recipes/nekomas_hollow_logs/hollow_bamboo_block.json}
 * for exactly that reason. Quark's three Quark-wood recipes ({@code
 * hollow_blossom_log}, {@code hollow_azalea_log}, {@code hollow_ancient_log}) are NOT among the
 * ten and stay exactly as shipped -- Quark has no NF counterpart for those woods, so nothing here
 * touches them.
 *
 * <p>Import-free of both nekomasfixed and Quark -- gated purely on {@link ModList} presence
 * checks by string id, exactly like every other optional-mod gate in this module's entry points.
 * Only when BOTH {@code nekomasfixed} and {@code quark} are loaded does this pack mount at all; on
 * any other load order (Quark alone, NF alone, neither) the method returns before touching the
 * jar's resource tree, and Quark's own hollow-log recipes -- flag condition and all -- load
 * exactly as shipped.
 *
 * <p>Filtered to {@link PackType#SERVER_DATA} only, unlike {@link BuildingBridgesOverridesPack}
 * and {@link SupplementariesJarOverridesPack}: this pack ships nothing under {@code assets/}, so
 * there is nothing for it to contribute on the {@code CLIENT_RESOURCES} pass.
 *
 * <p>Otherwise the exact shape those two classes already establish: {@code
 * AddPackFindersEvent}, {@code ModList.getModFileById(MODID).getFile().findResource(...)}, {@code
 * PathPackResources}, {@code Pack.readMetaAndCreate(..., Pack.Position.TOP, PackSource.BUILT_IN)},
 * with the same null-{@code Pack} guard (a missing {@code pack.mcmeta} would otherwise NPE later,
 * at pack-repository build time, far from the actual cause).
 *
 * <p><b>Static, deliberately.</b> This pack's contents follow mod presence only, never the {@code
 * unifyHollowLogs} config toggle -- BB ships no custom recipe-condition type, so a recipe file is
 * either loaded or it is not, decided once at datapack-load time and never re-decided from a config
 * value. Presence-gating the mount itself is what keeps Quark 100% untouched whenever NF is absent,
 * config aside.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class NekomasQuarkHollowLogOverridesPack {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PACK_ID = "buildingbridges/nekomas_quark_hollow_logs";
    private static final Component PACK_TITLE =
            Component.literal("Not Mine Legacy: Building Bridges Hollow-Log Unification");

    private NekomasQuarkHollowLogOverridesPack() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }
        if (!ModList.get().isLoaded("nekomasfixed") || !ModList.get().isLoaded("quark")) {
            // Either mod missing: leave Quark's own hollow-log recipes (and, if NF is present but
            // Quark isn't, nothing to override at all) completely untouched by not contributing
            // this pack.
            return;
        }

        try {
            IModFile modFile = ModList.get().getModFileById(BuildingBridges.MODID).getFile();
            Path resourcePath = modFile.findResource(
                    "META-INF", "resourcepacks", "nekomas_quark_hollow_logs");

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
                LOGGER.warn("[BuildingBridges] Nekoma's Fixed x Quark hollow-log override pack not found in jar ({}) — skipping for {}",
                        resourcePath, event.getPackType());
                return;
            }

            event.addRepositorySource(consumer -> consumer.accept(pack));
            LOGGER.info("[BuildingBridges] Registered Nekoma's Fixed x Quark hollow-log override pack at TOP priority for {}",
                    event.getPackType());
        } catch (Exception e) {
            LOGGER.error("[BuildingBridges] Failed to register Nekoma's Fixed x Quark hollow-log override pack", e);
        }
    }
}
