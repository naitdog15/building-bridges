package com.temog.notminelegacy.buildingbridges.network;

import java.util.function.Supplier;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearClientState;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * S2C, on login: whether the server's Create Nuclear x Enlightend radiation merge is active. The client's radiation
 * HUD follows the server, so a client whose own config differs does not hide Enlightend's overlay on a server
 * that still runs Enlightend's radiation. The holder it writes ({@link NuclearClientState}) has no client imports,
 * so this class loads on a dedicated server.
 */
public class NuclearStatePacket {

    private final boolean active;

    public NuclearStatePacket(boolean active) {
        this.active = active;
    }

    public boolean active() {
        return active;
    }

    public static void encode(NuclearStatePacket msg, FriendlyByteBuf buf) {
        buf.writeBoolean(msg.active);
    }

    public static NuclearStatePacket decode(FriendlyByteBuf buf) {
        return new NuclearStatePacket(buf.readBoolean());
    }

    public static void handle(NuclearStatePacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> NuclearClientState.set(msg.active));
        ctx.get().setPacketHandled(true);
    }
}
