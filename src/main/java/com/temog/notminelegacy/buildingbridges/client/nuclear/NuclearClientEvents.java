package com.temog.notminelegacy.buildingbridges.client.nuclear;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearClientState;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forgets the server's radiation-merge state when the connection ends, so the next server is asked afresh. */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class NuclearClientEvents {
    private NuclearClientEvents() {}

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        NuclearClientState.clear();
    }
}
