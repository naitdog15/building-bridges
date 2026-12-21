package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.model.*;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import java.io.*;
import java.util.*;

public final class ConfigUiNetwork {
    private ConfigUiNetwork() {}
    public static void register(SimpleChannel ch) {
        ch.messageBuilder(ConfigSnapshotRequestPacket.class, 6, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ConfigSnapshotRequestPacket::encode).decoder(ConfigSnapshotRequestPacket::decode).consumerNetworkThread(ConfigSnapshotRequestPacket::handle).add();
        ch.messageBuilder(ConfigSnapshotPacket.class, 7, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ConfigSnapshotPacket::encode).decoder(ConfigSnapshotPacket::decode).consumerNetworkThread(ConfigSnapshotPacket::handle).add();
        ch.messageBuilder(ConfigEditPacket.class, 8, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ConfigEditPacket::encode).decoder(ConfigEditPacket::decode).consumerNetworkThread(ConfigEditPacket::handle).add();
        ch.messageBuilder(ConfigEditResultPacket.class, 9, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ConfigEditResultPacket::encode).decoder(ConfigEditResultPacket::decode).consumerNetworkThread(ConfigEditResultPacket::handle).add();
        ch.messageBuilder(ConfigMirrorPacket.class, 10, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ConfigMirrorPacket::encode).decoder(ConfigMirrorPacket::decode).consumerNetworkThread(ConfigMirrorPacket::handle).add();
    }
    @FunctionalInterface interface Writer { void write(DataOutput out) throws IOException; }
    @FunctionalInterface interface Reader<T> { T read(DataInput in, WireLimits limits) throws IOException; }
    static void encode(FriendlyByteBuf buf, Writer writer) {
        try { writer.write(new ByteBufOutputStream(buf)); } catch (IOException e) { throw new IllegalArgumentException("Invalid config packet", e); }
    }
    static <T> T decode(FriendlyByteBuf buf, boolean c2s, Reader<T> reader) {
        if (buf.readableBytes() > (c2s ? WireLimits.C2S_BYTES : WireLimits.S2C_BYTES)) throw new IllegalArgumentException("Config packet too large");
        try {
            T result = reader.read(new ByteBufInputStream(buf), new WireLimits(WireLimits.S2C_BYTES * 4));
            if (buf.isReadable()) throw new IOException("Trailing packet data");
            return result;
        } catch (IOException | RuntimeException e) { throw new IllegalArgumentException("Malformed config packet", e); }
    }
    static String string(DataInput in, int max, WireLimits lim) throws IOException { return WireCodec.readString(in, max, lim); }
    static void string(DataOutput out, String s, int max) throws IOException { WireCodec.writeString(out, s, max); }
    static WireKey key(DataInput in, WireLimits lim) throws IOException {
        var k = WireCodec.readKey(in, lim); return new WireKey(k.getKey(), k.getValue());
    }
    static void key(DataOutput out, WireKey k) throws IOException { WireCodec.writeKey(out, k.storeId(), k.path()); }
    static int count(DataInput in, int max, WireLimits lim) throws IOException {
        int n = WireCodec.readCount(in, max); lim.claim(n * 32); return n;
    }
    static <T> T ordinal(DataInput in, T[] values) throws IOException { return values[WireCodec.readCount(in, values.length - 1)]; }
    static void stores(DataOutput out, List<StoreValuesData> stores) throws IOException {
        WireLimits.count(stores.size(), WireLimits.MAX_STORES); WireCodec.writeVarInt(out, stores.size());
        for (var s : stores) {
            string(out, s.storeId(), WireLimits.STORE_CHARS); out.writeBoolean(s.available()); out.writeLong(s.schemaHash());
            WireLimits.count(s.values().size(), WireLimits.MAX_VALUES); WireCodec.writeVarInt(out, s.values().size());
            for (var v : s.values()) {
                WireLimits.key(s.storeId(), v.path()); WireCodec.writeVarInt(out, v.path().size());
                for (String segment : v.path()) string(out, segment, WireLimits.SEGMENT_CHARS);
                string(out, v.encoded(), WireLimits.VALUE_CHARS);
            }
        }
    }
    static List<StoreValuesData> stores(DataInput in, WireLimits lim) throws IOException {
        int n = count(in, WireLimits.MAX_STORES, lim); List<StoreValuesData> result = new ArrayList<>(n); Set<String> seen = new HashSet<>();
        for (int i = 0; i < n; i++) {
            String id = string(in, WireLimits.STORE_CHARS, lim); WireCodec.requireUnique(seen, id);
            boolean available = in.readBoolean(); long hash = in.readLong(); int size = count(in, WireLimits.MAX_VALUES, lim);
            List<WireValue> values = new ArrayList<>(size); Set<WireKey> keys = new HashSet<>();
            for (int j = 0; j < size; j++) {
                int parts = count(in, WireLimits.MAX_PATH, lim); List<String> path = new ArrayList<>(parts);
                for (int part = 0; part < parts; part++) path.add(string(in, WireLimits.SEGMENT_CHARS, lim));
                WireLimits.key(id, path); WireKey k = new WireKey(id, path);
                WireCodec.requireUnique(keys, k); String encoded = string(in, WireLimits.VALUE_CHARS, lim);
                ConfigValues.decode(encoded, WireLimits.MAX_LIST, WireLimits.VALUE_CHARS); values.add(new WireValue(k.path(), encoded));
            }
            result.add(new StoreValuesData(id, available, hash, values));
        }
        return List.copyOf(result);
    }
    static void flags(DataOutput out, Map<String, Boolean> flags) throws IOException {
        WireLimits.count(flags.size(), WireLimits.MAX_MODS); WireCodec.writeVarInt(out, flags.size());
        for (var e : flags.entrySet()) { string(out, e.getKey(), WireLimits.STORE_CHARS); out.writeBoolean(e.getValue()); }
    }
    static Map<String, Boolean> flags(DataInput in, WireLimits lim) throws IOException {
        int n = count(in, WireLimits.MAX_MODS, lim); Map<String, Boolean> result = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            String key = string(in, WireLimits.STORE_CHARS, lim);
            if (result.putIfAbsent(key, in.readBoolean()) != null) throw new IOException("Duplicate flag");
        }
        return Map.copyOf(result);
    }
    static void pending(DataOutput out, List<WirePending> pending) throws IOException {
        WireLimits.count(pending.size(), WireLimits.MAX_VALUES); WireCodec.writeVarInt(out, pending.size());
        for (var p : pending) { key(out, p.key()); WireCodec.writeVarInt(out, p.timing().ordinal()); }
    }
    static List<WirePending> pending(DataInput in, WireLimits lim) throws IOException {
        int n = count(in, WireLimits.MAX_VALUES, lim); List<WirePending> result = new ArrayList<>(n);
        for (int i = 0; i < n; i++) result.add(new WirePending(key(in, lim), ordinal(in, ApplyTiming.values())));
        return List.copyOf(result);
    }
    public static List<WirePending> pending(Set<PendingAction> actions) {
        return actions.stream().map(a -> new WirePending(WireKey.of(a.key()), a.timing())).toList();
    }
}
