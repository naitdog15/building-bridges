package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.client.VariantChestClientCache;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C: "entity N is wearing variant chest &lt;key&gt;". An empty key clears the
 * client-side entry (chest removed / replaced by a mixed vanilla pair).
 *
 * The client-only cache class is referenced solely inside the enqueued lambda,
 * so it is never classloaded on a dedicated server (this packet is
 * PLAY_TO_CLIENT and the lambda body only executes on the client).
 */
public class VariantChestSyncPacket {

    private final int entityId;
    private final String variantKey;

    public VariantChestSyncPacket(int entityId, String variantKey) {
        this.entityId = entityId;
        this.variantKey = variantKey;
    }

    public static void encode(VariantChestSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeUtf(msg.variantKey);
    }

    public static VariantChestSyncPacket decode(FriendlyByteBuf buf) {
        return new VariantChestSyncPacket(buf.readVarInt(), buf.readUtf());
    }

    public static void handle(VariantChestSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> VariantChestClientCache.apply(msg.entityId, msg.variantKey));
        ctx.get().setPacketHandled(true);
    }
}
