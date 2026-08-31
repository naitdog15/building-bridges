package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * One-shot logger that reports which resource pack actually provided the
 * twilightforest:firefly model + buildingbridges:firefly_goo texture at runtime.
 * Fires on first world join, then no-ops. Lets us verify whether the override
 * pack is winning priority vs being shadowed by another pack.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class FireflyOverrideDiagnostic {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static boolean reported = false;

    private FireflyOverrideDiagnostic() {}

    @SubscribeEvent
    public static void onClientJoin(ClientPlayerNetworkEvent.LoggingIn event) {
        if (reported) {
            return;
        }
        reported = true;
        ResourceManager mgr = Minecraft.getInstance().getResourceManager();

        logResource(mgr, new ResourceLocation("twilightforest", "models/block/firefly.json"),
                "block model");
        logResource(mgr, new ResourceLocation("twilightforest", "models/item/firefly.json"),
                "item model");
        logResource(mgr, new ResourceLocation("twilightforest", "blockstates/firefly.json"),
                "blockstate");
        logResource(mgr, new ResourceLocation("buildingbridges", "textures/block/firefly_goo.png"),
                "goo texture");
    }

    private static void logResource(ResourceManager mgr, ResourceLocation loc, String label) {
        mgr.getResource(loc).ifPresentOrElse(
                res -> LOGGER.info("[BuildingBridges/diag] {} ({}) provided by pack: {}",
                        label, loc, res.sourcePackId()),
                () -> LOGGER.warn("[BuildingBridges/diag] {} ({}) NOT FOUND in any pack",
                        label, loc)
        );
    }
}
