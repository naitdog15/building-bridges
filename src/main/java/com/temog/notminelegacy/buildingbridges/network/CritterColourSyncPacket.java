package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.client.ClientCritterColours;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C: "entity N has snail colour / dragonfly variant V" (kind 0 = snail colour -1..15,
 * kind 1 = dragonfly variant -1..2). Entity ForgeData is never synced by vanilla, so this mirrors
 * {@code CritterColours}. The client-only store is touched solely inside the enqueued lambda, so
 * it is never classloaded on a dedicated server (PLAY_TO_CLIENT only).
 */
public class CritterColourSyncPacket {

    private final int entityId;
    private final byte kind;
    private final int value;

    public CritterColourSyncPacket(int entityId, byte kind, int value) {
        this.entityId = entityId;
        this.kind = kind;
        this.value = value;
    }

    public static void encode(CritterColourSyncPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeByte(msg.kind);
        buf.writeVarInt(msg.value + 1); // -1 -> 0, keeps the varint non-negative
    }

    public static CritterColourSyncPacket decode(FriendlyByteBuf buf) {
        int id = buf.readVarInt();
        byte kind = buf.readByte();
        int value = buf.readVarInt() - 1;
        return new CritterColourSyncPacket(id, kind, value);
    }

    public static void handle(CritterColourSyncPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientCritterColours.apply(msg.entityId, msg.kind, msg.value));
        ctx.get().setPacketHandled(true);
    }
}
