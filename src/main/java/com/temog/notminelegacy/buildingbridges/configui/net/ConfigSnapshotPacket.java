package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.client.configui.net.ClientConfigNet;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
import com.temog.notminelegacy.buildingbridges.configui.catalog.BridgeCatalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.network.*;
import java.util.*;
import java.util.function.Supplier;

public record ConfigSnapshotPacket(int requestId, boolean canEdit, List<StoreValuesData> stores,
        Map<String, Boolean> modsPresent, List<WirePending> pending, Map<String, Boolean> latches, boolean last) {
    public ConfigSnapshotPacket { stores = List.copyOf(stores); modsPresent = Map.copyOf(modsPresent); pending = List.copyOf(pending); latches = Map.copyOf(latches); }
    public static void encode(ConfigSnapshotPacket p, FriendlyByteBuf b) {
        ConfigUiNetwork.encode(b, out -> {
            out.writeInt(p.requestId); out.writeBoolean(p.canEdit); ConfigUiNetwork.stores(out, p.stores);
            ConfigUiNetwork.flags(out, p.modsPresent); ConfigUiNetwork.pending(out, p.pending); ConfigUiNetwork.flags(out, p.latches); out.writeBoolean(p.last);
        });
    }
    public static ConfigSnapshotPacket decode(FriendlyByteBuf b) {
        return ConfigUiNetwork.decode(b, false, (in, lim) -> new ConfigSnapshotPacket(in.readInt(), in.readBoolean(),
                ConfigUiNetwork.stores(in, lim), ConfigUiNetwork.flags(in, lim), ConfigUiNetwork.pending(in, lim), ConfigUiNetwork.flags(in, lim), in.readBoolean()));
    }
    public static void handle(ConfigSnapshotPacket p, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get(); context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientConfigNet.onSnapshot(p)));
        context.setPacketHandled(true);
    }
    private int bytes() {
        var buf = new FriendlyByteBuf(Unpooled.buffer()); try { encode(this, buf); return buf.readableBytes(); } finally { buf.release(); }
    }
    public static void send(ServerPlayer player, int requestId, List<StoreValuesData> stores) {
        Map<String, Boolean> mods = new LinkedHashMap<>();
        BridgeCatalog.get().bridges().forEach(bridge -> {
            bridge.requiredMods().forEach(id -> mods.put(id, ModList.get().isLoaded(id)));
            bridge.optionalMods().forEach(id -> mods.put(id, ModList.get().isLoaded(id)));
        });
        SessionMode mode = ConfigEditService.modeFor(player);
        var pending = ConfigUiNetwork.pending(RestartTracker.pending(mode).stream()
                .filter(a -> com.temog.notminelegacy.buildingbridges.configui.store.ConfigStores.get(a.key().storeId())
                        .map(s -> s.side() != StoreSide.CLIENT).orElse(false)).collect(java.util.stream.Collectors.toSet()));
        List<StoreValuesData> boundedStores = new ArrayList<>();
        for (StoreValuesData store : stores) {
            if (new ConfigSnapshotPacket(requestId, ConfigUiPermissions.canEdit(player), List.of(store), mods, pending, BridgeLatches.all(), false).bytes() <= WireLimits.SNAPSHOT_BYTES) {
                boundedStores.add(store); continue;
            }
            // An unusually large store is repeated across chunks; the client joins its relative paths.
            List<WireValue> values = new ArrayList<>();
            for (WireValue value : store.values()) {
                values.add(value);
                StoreValuesData trialStore = new StoreValuesData(store.storeId(), store.available(), store.schemaHash(), values);
                if (new ConfigSnapshotPacket(requestId, ConfigUiPermissions.canEdit(player), List.of(trialStore), mods, pending, BridgeLatches.all(), false).bytes() > WireLimits.SNAPSHOT_BYTES) {
                    values.remove(values.size() - 1);
                    if (values.isEmpty()) throw new IllegalStateException("Config snapshot metadata exceeds packet limit");
                    boundedStores.add(new StoreValuesData(store.storeId(), store.available(), store.schemaHash(), values));
                    values = new ArrayList<>(); values.add(value);
                }
            }
            boundedStores.add(new StoreValuesData(store.storeId(), store.available(), store.schemaHash(), values));
        }
        List<StoreValuesData> chunk = new ArrayList<>();
        for (StoreValuesData store : boundedStores) {
            List<StoreValuesData> trial = new ArrayList<>(chunk); trial.add(store);
            if (!chunk.isEmpty() && (chunk.stream().anyMatch(s -> s.storeId().equals(store.storeId()))
                    || new ConfigSnapshotPacket(requestId, ConfigUiPermissions.canEdit(player), trial, mods, pending, BridgeLatches.all(), false).bytes() > WireLimits.SNAPSHOT_BYTES)) {
                sendOne(player, new ConfigSnapshotPacket(requestId, ConfigUiPermissions.canEdit(player), chunk, mods, pending, BridgeLatches.all(), false)); chunk = new ArrayList<>();
            }
            chunk.add(store);
        }
        sendOne(player, new ConfigSnapshotPacket(requestId, ConfigUiPermissions.canEdit(player), chunk, mods, pending, BridgeLatches.all(), true));
    }
    private static void sendOne(ServerPlayer player, ConfigSnapshotPacket packet) {
        BuildingBridgesNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
}
