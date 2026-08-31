package com.temog.notminelegacy.buildingbridges.network;

import com.temog.notminelegacy.buildingbridges.compat.CrocodilianGripSupport;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S: "I pressed attack while gripped by a crocodilian — hit my captor." No payload beyond the
 * sender's own identity (implicit from the packet context): the server resolves "my captor" itself
 * from the sender's own current {@code getVehicle()}, never trusting a client-sent entity ID, so
 * there's nothing here for a modified client to spoof into attacking an arbitrary entity — if the
 * sender isn't actually riding a crocodilian when this arrives, it's simply a no-op.
 *
 * See {@code client.GripStruggleAttackInput} for why this exists instead of relying on normal
 * crosshair targeting: the captor sits ~2 blocks away at an awkward angle behind/below the rider,
 * and repeated fixes to the seat-position/rotation jitter that made ordinary raycasting unreliable
 * there never fully closed the gap. A gripped player being able to fight back is core to the grip
 * mechanic, not something that should depend on precise aim against a moving, oddly-placed target.
 */
public class GripStruggleAttackPacket {

    public static void encode(GripStruggleAttackPacket msg, FriendlyByteBuf buf) {}

    public static GripStruggleAttackPacket decode(FriendlyByteBuf buf) {
        return new GripStruggleAttackPacket();
    }

    public static void handle(GripStruggleAttackPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ServerPlayer sender = ctx.get().getSender();
        ctx.get().enqueueWork(() -> {
            if (sender == null) return;
            Entity vehicle = sender.getVehicle();
            if (!CrocodilianGripSupport.isCrocodilian(vehicle)) return;
            sender.attack(vehicle);
        });
        ctx.get().setPacketHandled(true);
    }
}
