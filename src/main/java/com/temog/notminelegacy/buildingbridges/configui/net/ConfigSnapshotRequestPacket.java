package com.temog.notminelegacy.buildingbridges.configui.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

public record ConfigSnapshotRequestPacket(int requestId, List<String> storeIds) {
    public ConfigSnapshotRequestPacket { storeIds = List.copyOf(storeIds); }
    public static void encode(ConfigSnapshotRequestPacket p, FriendlyByteBuf b) {
        ConfigUiNetwork.encode(b, out -> {
            out.writeInt(p.requestId); WireLimits.count(p.storeIds.size(), WireLimits.MAX_STORES); WireCodec.writeVarInt(out, p.storeIds.size());
            for (String id : p.storeIds) ConfigUiNetwork.string(out, id, WireLimits.STORE_CHARS);
        });
    }
    public static ConfigSnapshotRequestPacket decode(FriendlyByteBuf b) {
        return ConfigUiNetwork.decode(b, true, (in, lim) -> {
            int id = in.readInt(), n = ConfigUiNetwork.count(in, WireLimits.MAX_STORES, lim); List<String> stores = new ArrayList<>(n);
            for (int i = 0; i < n; i++) stores.add(ConfigUiNetwork.string(in, WireLimits.STORE_CHARS, lim));
            return new ConfigSnapshotRequestPacket(id, stores);
        });
    }
    public static void handle(ConfigSnapshotRequestPacket p, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get(); context.enqueueWork(() -> {
            var player = context.getSender(); if (player == null) return;
            if (!ConfigUiServerEvents.allowSnapshot(player.getUUID())) {
                com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork.CHANNEL.send(
                        net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                        new ConfigEditResultPacket(p.requestId,
                                com.temog.notminelegacy.buildingbridges.configui.model.EditResult.rejected(
                                        com.temog.notminelegacy.buildingbridges.configui.model.EditError.Code.RATE_LIMITED, "Snapshot requests are limited"), List.of()));
                return;
            }
            if (p.storeIds.size() > WireLimits.MAX_STORES || p.storeIds.stream().anyMatch(s -> s == null || s.isEmpty()
                    || s.indexOf('\0') >= 0 || s.length() > WireLimits.STORE_CHARS)) {
                // Answer instead of going silent, so the requester fails fast rather than timing out.
                com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork.CHANNEL.send(
                        net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                        new ConfigEditResultPacket(p.requestId,
                                com.temog.notminelegacy.buildingbridges.configui.model.EditResult.rejected(
                                        com.temog.notminelegacy.buildingbridges.configui.model.EditError.Code.MALFORMED, "Invalid store id"), List.of()));
                return;
            }
            // Read access is intentional: any player may view non-client store values read-only; edits need canEdit.
            ConfigSnapshotPacket.send(player, p.requestId, ConfigEditService.snapshot(p.storeIds));
        }); context.setPacketHandled(true);
    }
}
