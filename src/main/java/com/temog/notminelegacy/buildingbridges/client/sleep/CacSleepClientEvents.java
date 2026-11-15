package com.temog.notminelegacy.buildingbridges.client.sleep;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Keeps {@link CacSleepClientCache} bounded: evict on entity leave, clear on login/logout/level unload. */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class CacSleepClientEvents {

    private CacSleepClientEvents() {}

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            CacSleepClientCache.remove(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        CacSleepClientCache.clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        CacSleepClientCache.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            CacSleepClientCache.clear();
        }
    }
}
