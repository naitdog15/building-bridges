package com.temog.notminelegacy.buildingbridges.client.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.net.*;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import net.minecraft.client.Minecraft;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Request bookkeeping is confined to the client main thread. */
public final class ClientConfigNet {
    private ClientConfigNet() {}
    private static int nextId;
    private record Request<T>(long deadline, CompletableFuture<T> future) {}
    private static final Map<Integer, Request<ConfigSnapshotPacket>> SNAPSHOTS = new HashMap<>();
    private static final Map<Integer, Request<EditResult>> EDITS = new HashMap<>();
    private static final Map<Integer, List<StoreValuesData>> CHUNKS = new HashMap<>();
    private static final Set<ClientConfigSession> SESSIONS = new LinkedHashSet<>();
    static void add(ClientConfigSession session) { SESSIONS.add(session); }
    static void remove(ClientConfigSession session) { SESSIONS.remove(session); }
    private static int id() {
        do { nextId = nextId == Integer.MAX_VALUE ? 1 : nextId + 1; } while (SNAPSHOTS.containsKey(nextId) || EDITS.containsKey(nextId));
        return nextId;
    }
    static CompletableFuture<ConfigSnapshotPacket> requestSnapshot(List<String> storeIds) {
        CompletableFuture<ConfigSnapshotPacket> future = new CompletableFuture<>();
        if (Minecraft.getInstance().getConnection() == null) { future.completeExceptionally(new IllegalStateException("disconnected")); return future; }
        int id = id(); SNAPSHOTS.put(id, new Request<>(System.nanoTime() + 10_000_000_000L, future));
        try { BuildingBridgesNetwork.CHANNEL.sendToServer(new ConfigSnapshotRequestPacket(id, storeIds)); }
        catch (RuntimeException e) { SNAPSHOTS.remove(id); future.completeExceptionally(e); }
        return future;
    }
    static CompletableFuture<EditResult> sendEdits(List<ConfigEdit> edits) {
        CompletableFuture<EditResult> future = new CompletableFuture<>();
        if (Minecraft.getInstance().getConnection() == null) { future.complete(EditResult.rejected(EditError.Code.TIMEOUT, "disconnected")); return future; }
        int id = id();
        try {
            ConfigEditPacket packet = packet(id, edits);
            if (edits.size() > WireLimits.MAX_EDITS || packet.encodedSize() > WireLimits.CLIENT_BYTES) {
                future.complete(EditResult.rejected(EditError.Code.TOO_MANY, null)); return future;
            }
            EDITS.put(id, new Request<>(System.nanoTime() + 10_000_000_000L, future)); BuildingBridgesNetwork.CHANNEL.sendToServer(packet);
        } catch (RuntimeException e) { EDITS.remove(id); future.complete(EditResult.rejected(EditError.Code.MALFORMED, "Cannot encode submission")); }
        return future;
    }
    static ConfigEditPacket packet(int id, List<ConfigEdit> edits) {
        return new ConfigEditPacket(id, edits.stream().map(edit -> new WireEdit(WireKey.of(edit.key()),
                ConfigValues.encode(edit.value()), ConfigValues.encode(edit.expected()))).toList());
    }
    public static void onSnapshot(ConfigSnapshotPacket p) {
        // Every server packet is authoritative, even when the originating request timed out.
        // Edit replies carry their store values as snapshot chunks under the edit's request id.
        if (!p.last() && !SNAPSHOTS.containsKey(p.requestId()) && !EDITS.containsKey(p.requestId())) return;
        List<StoreValuesData> chunks = CHUNKS.computeIfAbsent(p.requestId(), key -> new ArrayList<>());
        if (chunks.size() + p.stores().size() > WireLimits.MAX_VALUES
                || chunks.stream().mapToLong(s -> s.values().size()).sum()
                + p.stores().stream().mapToLong(s -> s.values().size()).sum() > WireLimits.MAX_VALUES
                || retainedChars(chunks) + retainedChars(p.stores()) > WireLimits.S2C_BYTES) {
            CHUNKS.remove(p.requestId()); var request = SNAPSHOTS.remove(p.requestId());
            if (request != null) request.future.completeExceptionally(new IllegalStateException("Snapshot too large")); return;
        }
        chunks.addAll(p.stores()); if (!p.last()) return;
        CHUNKS.remove(p.requestId());
        Map<String, StoreValuesData> joined = new LinkedHashMap<>();
        for (StoreValuesData store : chunks) {
            var before = joined.get(store.storeId());
            if (before == null) joined.put(store.storeId(), store);
            else {
                if (before.schemaHash() != store.schemaHash() || before.available() != store.available()) {
                    var request = SNAPSHOTS.remove(p.requestId());
                    if (request != null) request.future.completeExceptionally(new IllegalStateException("Inconsistent snapshot")); return;
                }
                List<WireValue> values = new ArrayList<>(before.values()); values.addAll(store.values());
                joined.put(store.storeId(), new StoreValuesData(store.storeId(), store.available(), store.schemaHash(), values));
            }
        }
        if (joined.size() > WireLimits.MAX_STORES) return;
        ConfigSnapshotPacket merged = new ConfigSnapshotPacket(p.requestId(), p.canEdit(), List.copyOf(joined.values()), p.modsPresent(), p.pending(), p.latches(), true);
        for (var session : List.copyOf(SESSIONS)) session.accept(merged);
        var request = SNAPSHOTS.remove(p.requestId()); if (request != null) request.future.complete(merged);
    }
    private static long retainedChars(List<StoreValuesData> stores) {
        long total = 0;
        for (var store : stores) for (var value : store.values()) {
            total += value.encoded().length() + store.storeId().length() + 32L;
            for (String segment : value.path()) total += segment.length();
        }
        return total;
    }
    /** The integrated server's own player reads live local values, so the server mirror is ignored there. */
    public static void onMirror(ConfigMirrorPacket p) {
        if (Minecraft.getInstance().isLocalServer()) return;
        com.temog.notminelegacy.buildingbridges.configui.ServerValueMirror.replace(p.values(), p.latches());
    }
    public static void onEditResult(ConfigEditResultPacket p) {
        for (var session : List.copyOf(SESSIONS)) session.accept(p.stores());
        var snapshot = SNAPSHOTS.remove(p.requestId());
        if (snapshot != null) {
            CHUNKS.remove(p.requestId()); snapshot.future.completeExceptionally(new IllegalStateException(
                    p.errors().isEmpty() ? "Snapshot rejected" : p.errors().get(0).code().name()));
        }
        var request = EDITS.remove(p.requestId());
        if (request != null) request.future.complete(p.result(Minecraft.getInstance().hasSingleplayerServer() ? SessionMode.INTEGRATED : SessionMode.REMOTE));
    }
    static void tick() {
        long now = System.nanoTime();
        List<CompletableFuture<ConfigSnapshotPacket>> expiredSnapshots = new ArrayList<>();
        SNAPSHOTS.entrySet().removeIf(e -> {
            if (now - e.getValue().deadline >= 0) { expiredSnapshots.add(e.getValue().future); CHUNKS.remove(e.getKey()); return true; } return false;
        });
        expiredSnapshots.forEach(f -> f.completeExceptionally(new IllegalStateException("Snapshot timeout")));
        List<CompletableFuture<EditResult>> expiredEdits = new ArrayList<>();
        EDITS.entrySet().removeIf(e -> { if (now - e.getValue().deadline >= 0) { expiredEdits.add(e.getValue().future); return true; } return false; });
        expiredEdits.forEach(f -> f.complete(EditResult.rejected(EditError.Code.TIMEOUT, "Unknown outcome; refreshing settings")));
        for (var session : List.copyOf(SESSIONS)) session.pollMirror();
    }
    static void disconnect() {
        var snapshots = List.copyOf(SNAPSHOTS.values()); var edits = List.copyOf(EDITS.values());
        SNAPSHOTS.clear(); EDITS.clear(); CHUNKS.clear();
        // Close first: completion callbacks must never start another local write after disconnect.
        for (var session : List.copyOf(SESSIONS)) session.disconnected();
        snapshots.forEach(r -> r.future.completeExceptionally(new IllegalStateException("disconnected")));
        edits.forEach(r -> r.future.complete(EditResult.rejected(EditError.Code.TIMEOUT, "disconnected")));
    }
}
