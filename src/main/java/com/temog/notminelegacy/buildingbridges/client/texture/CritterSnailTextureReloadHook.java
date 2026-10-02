package com.temog.notminelegacy.buildingbridges.client.texture;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Clears the generated snail textures whenever client resources reload. */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CritterSnailTextureReloadHook {
    private CritterSnailTextureReloadHook() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) rm -> CritterSnailTextureFactory.clear());
    }
}
