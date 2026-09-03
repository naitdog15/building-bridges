package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.render.QuarkHollowLogStorageRenderer;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Registers {@link QuarkHollowLogStorageRenderer} for the block entity that upgrades Quark's
 * hollow logs with Nekoma's Fixed's storage design. A dedicated subscriber rather than another
 * handler folded into {@link BuildingBridgesClientEvents} on purpose -- this class and its
 * server-side counterpart were built as two separate, non-overlapping pieces of work, and giving
 * the render registration its own file means neither piece ever has to touch the other's edits to
 * land. It also keeps this class import-free of every optional mod, as required of anything Forge
 * loads unconditionally through {@code @Mod.EventBusSubscriber}: it names only BuildingBridges' own
 * block entry and renderer, never a Quark or Nekoma's Fixed type.
 *
 * <p>Registration itself is never gated. The block entity type this hands a renderer to exists on
 * every load order and resolves to an empty set of valid blocks whenever Quark or Nekoma's Fixed is
 * missing, so no block entity of that type is ever created and this renderer is simply never asked
 * to draw anything -- registering it unconditionally costs nothing and keeps this class as dumb
 * plumbing rather than another place that has to know about mod presence.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class QuarkHollowLogClientEvents {

    private QuarkHollowLogClientEvents() {}

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BuildingBridgesBlocks.QUARK_HOLLOW_LOG_STORAGE.get(),
                QuarkHollowLogStorageRenderer::new);
    }
}
