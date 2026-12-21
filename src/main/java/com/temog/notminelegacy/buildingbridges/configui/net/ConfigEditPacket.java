package com.temog.notminelegacy.buildingbridges.configui.net;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import net.minecraftforge.network.PacketDistributor;
import com.temog.notminelegacy.buildingbridges.configui.model.EditError;
import java.util.*;
import java.util.function.Supplier;

public record ConfigEditPacket(int requestId, List<WireEdit> edits) {
    public ConfigEditPacket { edits = List.copyOf(edits); }
    public static void encode(ConfigEditPacket p, FriendlyByteBuf b) {
        ConfigUiNetwork.encode(b, out -> {
            out.writeInt(p.requestId); WireLimits.count(p.edits.size(), WireLimits.MAX_EDITS); WireCodec.writeVarInt(out, p.edits.size());
            for (var edit : p.edits) {
                ConfigUiNetwork.key(out, edit.key()); ConfigUiNetwork.string(out, edit.encodedValue(), WireLimits.VALUE_CHARS);
                ConfigUiNetwork.string(out, edit.encodedExpected(), WireLimits.VALUE_CHARS);
            }
        });
    }
    public int encodedSize() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try { encode(this, buf); return buf.readableBytes(); } finally { buf.release(); }
    }
    public static ConfigEditPacket decode(FriendlyByteBuf b) {
        return ConfigUiNetwork.decode(b, true, (in, lim) -> {
            int id = in.readInt(), n = ConfigUiNetwork.count(in, WireLimits.MAX_EDITS, lim); List<WireEdit> edits = new ArrayList<>(n);
            for (int i = 0; i < n; i++) edits.add(new WireEdit(ConfigUiNetwork.key(in, lim),
                    ConfigUiNetwork.string(in, WireLimits.VALUE_CHARS, lim), ConfigUiNetwork.string(in, WireLimits.VALUE_CHARS, lim)));
            return new ConfigEditPacket(id, edits);
        });
    }
    public static void handle(ConfigEditPacket p, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get(); context.enqueueWork(() -> {
            var player = context.getSender(); if (player == null) return;
            var result = ConfigEditService.applyFromNetwork(player, p.edits);
            // A sender without permission (or over the rate limit) gets no store values back.
            boolean refused = result.errors().stream().anyMatch(e -> e != null
                    && (e.code() == EditError.Code.NO_PERMISSION || e.code() == EditError.Code.RATE_LIMITED));
            List<String> touched = refused ? List.of() : p.edits.stream().filter(Objects::nonNull).map(WireEdit::key)
                    .filter(Objects::nonNull).map(WireKey::storeId).distinct().limit(WireLimits.MAX_EDITS).toList();
            // Values travel in the size-bounded, chunked snapshot, sent first so the client has them when the
            // result completes its submit. The snapshot also refreshes permissions, pending actions and latches.
            ConfigSnapshotPacket.send(player, p.requestId, touched.isEmpty() ? List.of() : ConfigEditService.snapshot(touched));
            BuildingBridgesNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new ConfigEditResultPacket(p.requestId, result, List.of()));
        }); context.setPacketHandled(true);
    }
}
