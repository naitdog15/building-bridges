package com.temog.notminelegacy.buildingbridges.client;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side store of "entity id → variant chest item key", fed by
 * VariantChestSyncPacket (entity persistent NBT is server-only). Entries are
 * evicted when the entity leaves the client level and cleared wholesale on
 * disconnect, so despawned/dead entities never leave stale overlays behind.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, value = Dist.CLIENT)
public final class VariantChestClientCache {

    private static final Map<Integer, String> VARIANTS = new ConcurrentHashMap<>();

    private VariantChestClientCache() {}

    public static void apply(int entityId, String variantKey) {
        if (variantKey == null || variantKey.isEmpty()) {
            VARIANTS.remove(entityId);
        } else {
            VARIANTS.put(entityId, variantKey);
        }
    }

    @Nullable
    public static String get(int entityId) {
        return VARIANTS.get(entityId);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            VARIANTS.remove(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        VARIANTS.clear();
    }
}
