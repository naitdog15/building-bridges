package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.client.sleep.CacSleepClientCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C: "entity N is now asleep / awake" for the five CAC full-treatment sleepers. The sleep goal
 * is server-only, so the client otherwise cannot know. The client-only cache is touched solely
 * inside the enqueued lambda, so it is never classloaded on a dedicated server (PLAY_TO_CLIENT
 * only; mirrors {@link EntityEffectVisualsPacket}).
 */
public class CacSleepStatePacket {

    private final int entityId;
    private final boolean asleep;

    public CacSleepStatePacket(int entityId, boolean asleep) {
        this.entityId = entityId;
        this.asleep = asleep;
    }

    public static void encode(CacSleepStatePacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeBoolean(msg.asleep);
    }

    public static CacSleepStatePacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        boolean asleep = buf.readBoolean();
        return new CacSleepStatePacket(entityId, asleep);
    }

    public static void handle(CacSleepStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> CacSleepClientCache.applyFromPacket(msg.entityId, msg.asleep));
        ctx.get().setPacketHandled(true);
    }
}
