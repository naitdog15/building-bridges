package com.temog.notminelegacy.buildingbridges.client.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.*;
import com.temog.notminelegacy.buildingbridges.configui.catalog.*;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.net.*;
import com.temog.notminelegacy.buildingbridges.configui.store.*;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;
import java.util.*;
import java.util.concurrent.CompletableFuture;

final class ClientConfigSession implements ConfigSession {
    private final SessionMode mode;
    private final SchemaResolver schemas;
    private final Map<KeyRef, Object> serverValues = new HashMap<>();
    private final Map<String, StoreValuesData> stores = new HashMap<>();
    private Map<String, Boolean> mods = Map.of(), latches = Map.of();
    private Set<PendingAction> serverPending = Set.of();
    private final Set<Runnable> listeners = new LinkedHashSet<>();
    private final Set<CompletableFuture<EditResult>> submissions = new HashSet<>();
    private volatile boolean closed;
    private boolean loaded, offline, canEdit, refreshing;
    private boolean refreshQueued;
    private long nextRefreshAt;
    private int mirrorHash;

    ClientConfigSession(SessionMode mode) {
        this.mode = mode; schemas = BridgeCatalog.get().schemas();
        RestartTracker.captureJvmBaseline(ConfigStores.localValues(), schemas);
        ClientConfigNet.add(this); if (mode != SessionMode.DIRECT) refresh();
    }
    @Override public SessionMode mode() { return mode; }
    @Override public SchemaResolver schemas() { return schemas; }
    @Override public ValueSource values() {
        return key -> {
            ConfigStore store = ConfigStores.get(key.storeId()).orElse(null);
            if (store == null) return null;
            return mode == SessionMode.DIRECT || store.side() == StoreSide.CLIENT ? store.read(key.path()) : serverValues.get(key);
        };
    }
    @Override public EditPermission permission(StoreSide side) {
        if (side == StoreSide.CLIENT) return EditPermission.EDITABLE;
        if (closed || offline) return EditPermission.OFFLINE;
        if (mode == SessionMode.DIRECT) return EditPermission.EDITABLE;
        return !loaded ? EditPermission.LOADING : canEdit ? EditPermission.EDITABLE : EditPermission.NOT_OP;
    }
    @Override public boolean isModPresent(String id) { return mode == SessionMode.REMOTE ? mods.getOrDefault(id, false) : ModList.get().isLoaded(id); }
    @Override public boolean isStoreAvailable(String id) {
        ConfigStore local = ConfigStores.get(id).orElse(null); if (local == null) return false;
        if (mode == SessionMode.DIRECT || local.side() == StoreSide.CLIENT) return local.isAvailable();
        var remote = stores.get(id); return remote != null && remote.available() && schemas.store(id).isPresent() && schemas.hash(id) == remote.schemaHash();
    }
    @Override public Set<PendingAction> pendingActions() {
        Set<PendingAction> result = new LinkedHashSet<>(serverPending);
        for (var action : RestartTracker.pending(mode)) {
            if (mode == SessionMode.DIRECT || ConfigStores.get(action.key().storeId()).map(s -> s.side() == StoreSide.CLIENT).orElse(false)) result.add(action);
        }
        return Set.copyOf(result);
    }
    @Override public Optional<Boolean> latch(String id) {
        if (id == null) return Optional.empty();
        if (mode == SessionMode.DIRECT) return BridgeLatches.active(id);
        return ServerValueMirror.readiness() == ServerValueMirror.Readiness.READY
                ? ServerValueMirror.latch(id) : Optional.ofNullable(latches.get(id));
    }
    @Override public MasterView master(BridgeDef bridge) { return BridgeSwitch.view(bridge, values(), latch(bridge.latchId()), pendingActions()); }
    @Override public CompletableFuture<EditResult> submit(List<ConfigEdit> input) {
        if (closed) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.TIMEOUT, "Session closed"));
        List<ConfigEdit> edits;
        try { edits = List.copyOf(input); } catch (RuntimeException e) { return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.MALFORMED, "Invalid edits")); }
        Set<KeyRef> seen = new HashSet<>(); List<ConfigEdit> local = new ArrayList<>(), remote = new ArrayList<>();
        for (ConfigEdit edit : edits) {
            if (edit.key() == null) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.MALFORMED, "Missing key"));
            if (!seen.add(edit.key())) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.DUPLICATE_KEY, null));
            var store = ConfigStores.get(edit.key().storeId()).orElse(null);
            if (store == null) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.UNKNOWN_STORE, null));
            if (mode == SessionMode.DIRECT || store.side() == StoreSide.CLIENT) local.add(edit); else remote.add(edit);
            if (permission(store.side()) != EditPermission.EDITABLE) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.NO_PERMISSION, null));
            if (!isStoreAvailable(store.id())) return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.SCHEMA_MISMATCH, null));
        }
        try {
            if (remote.size() > WireLimits.MAX_EDITS || ClientConfigNet.packet(0, remote).encodedSize() > WireLimits.CLIENT_BYTES)
                return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.TOO_MANY, null));
        } catch (RuntimeException e) { return CompletableFuture.completedFuture(EditResult.rejected(EditError.Code.MALFORMED, "Cannot encode submission")); }
        // A save spanning this client's files and the server must not half-apply: check the local edits first,
        // so a rejection (invalid value, conflict, unavailable file) stops it before the server writes anything.
        // A disk failure during the later local write can still leave the server part applied (reported PARTIAL).
        if (!local.isEmpty() && !remote.isEmpty()) {
            EditResult localCheck;
            try { localCheck = ConfigEditService.checkLocal(local, mode); }
            catch (RuntimeException e) { localCheck = EditResult.rejected(EditError.Code.SAVE_FAILED, "Local check failed"); }
            if (localCheck != null) return CompletableFuture.completedFuture(localCheck);
        }
        CompletableFuture<EditResult> result = new CompletableFuture<>(); submissions.add(result);
        CompletableFuture<EditResult> server = remote.isEmpty() ? CompletableFuture.completedFuture(null) : ClientConfigNet.sendEdits(remote);
        server.thenAccept(remoteResult -> {
            if (closed) return;
            if (remoteResult != null && remoteResult.errors().stream().anyMatch(e -> e.code() == EditError.Code.TIMEOUT)) refresh();
            if (local.isEmpty()) { complete(result, remoteResult == null ? new EditResult(SubmitStatus.APPLIED, List.of(), List.of(), Set.of(), ApplyTiming.LIVE) : remoteResult); return; }
            CompletableFuture.supplyAsync(() -> closed ? EditResult.rejected(EditError.Code.TIMEOUT, "Session closed")
                    : ConfigEditService.applyLocal(local, mode), Util.ioPool()).whenComplete((localResult, failure) ->
                    Minecraft.getInstance().execute(() -> {
                        if (closed) return;
                        EditResult applied = failure == null ? localResult : EditResult.rejected(EditError.Code.SAVE_FAILED, "Local save failed");
                        complete(result, remoteResult == null ? applied : EditResult.merge(applied, remoteResult));
                    }));
        });
        return result;
    }
    private void complete(CompletableFuture<EditResult> future, EditResult result) {
        submissions.remove(future); changed(); future.complete(result);
    }
    @Override public void refresh() {
        if (closed || mode == SessionMode.DIRECT || refreshing) return;
        if (System.nanoTime() - nextRefreshAt < 0) { refreshQueued = true; return; }
        refreshQueued = false; nextRefreshAt = System.nanoTime() + 600_000_000L;
        refreshing = true;
        ClientConfigNet.requestSnapshot(List.of()).whenComplete((packet, failure) -> {
            refreshing = false; if (closed) return; offline = failure != null; changed();
        });
    }
    void accept(ConfigSnapshotPacket packet) {
        if (closed || mode == SessionMode.DIRECT) return;
        canEdit = packet.canEdit(); loaded = true; offline = false; mods = packet.modsPresent(); latches = packet.latches();
        Set<PendingAction> pending = new LinkedHashSet<>();
        for (var wire : packet.pending()) {
            var action = PendingAction.of(wire.key().toKeyRef(), wire.timing(), StoreSide.COMMON, mode); if (action != null) pending.add(action);
        }
        serverPending = Set.copyOf(pending); accept(packet.stores());
    }
    void accept(List<StoreValuesData> updates) {
        if (closed || mode == SessionMode.DIRECT) return;
        for (var store : updates) {
            stores.put(store.storeId(), store); serverValues.keySet().removeIf(key -> key.storeId().equals(store.storeId()));
            for (var value : store.values()) {
                Object decoded = ConfigValues.decode(value.encoded(), WireLimits.MAX_LIST, WireLimits.VALUE_CHARS);
                if (decoded != null) serverValues.put(new KeyRef(store.storeId(), value.path()), decoded);
            }
        }
        changed();
    }
    void pollMirror() {
        if (closed) return;
        int hash = ServerValueMirror.readiness().hashCode();
        for (var bridge : BridgeCatalog.get().bridges()) {
            for (var key : bridge.mirrorKeys()) hash = 31 * hash + ServerValueMirror.get(key).hashCode();
            if (bridge.latchId() != null) hash = 31 * hash + ServerValueMirror.latch(bridge.latchId()).hashCode();
        }
        if (hash != mirrorHash) {
            mirrorHash = hash;
            if (mode != SessionMode.DIRECT && ServerValueMirror.readiness() == ServerValueMirror.Readiness.READY) {
                for (var bridge : BridgeCatalog.get().bridges()) for (var key : bridge.mirrorKeys())
                    ServerValueMirror.get(key).ifPresent(value -> serverValues.put(key, value));
                refresh();
            }
            changed();
        }
        if (refreshQueued && System.nanoTime() - nextRefreshAt >= 0) refresh();
    }
    @Override public void addListener(Runnable listener) { if (!closed) listeners.add(Objects.requireNonNull(listener)); }
    @Override public void removeListener(Runnable listener) { listeners.remove(listener); }
    private void changed() {
        for (Runnable listener : List.copyOf(listeners)) {
            try { listener.run(); }
            catch (RuntimeException e) { com.mojang.logging.LogUtils.getLogger().warn("Config UI listener failed", e); }
        }
    }
    void disconnected() { close(); }
    @Override public void close() {
        if (closed) return; closed = true; listeners.clear(); ClientConfigNet.remove(this);
        var pending = List.copyOf(submissions); submissions.clear();
        pending.forEach(f -> f.complete(EditResult.rejected(EditError.Code.TIMEOUT, "disconnected")));
    }
}
