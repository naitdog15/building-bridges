package com.temog.notminelegacy.buildingbridges.configui.net;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.configui.catalog.BridgeCatalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.*;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;
import static com.temog.notminelegacy.buildingbridges.configui.model.EditError.Code.*;

/** All validation precedes persistence; EditApplier owns best-effort rollback. */
public final class ConfigEditService {
    private ConfigEditService() {}
    // Local writes share this lock with integrated-server writes. File stores additionally lock by file.
    private static final Object EDIT_LOCK = new Object();

    public static EditResult applyFromNetwork(ServerPlayer player, List<WireEdit> edits) {
        if (player == null || player.getServer() == null || !player.getServer().isSameThread())
            return EditResult.rejected(NO_PERMISSION, "Server thread required");
        if (!ConfigUiServerEvents.allowEdit(player.getUUID())) return EditResult.rejected(RATE_LIMITED, null);
        if (!ConfigUiPermissions.canEdit(player)) return EditResult.rejected(NO_PERMISSION, null);
        if (edits == null) return EditResult.rejected(MALFORMED, "Missing edits");
        if (edits.size() > WireLimits.MAX_EDITS) return EditResult.rejected(TOO_MANY, null);
        List<ConfigEdit> decoded = new ArrayList<>(); List<EditError> errors = new ArrayList<>();
        Set<WireKey> seen = new HashSet<>();
        for (WireEdit edit : edits) {
            KeyRef key = null;
            try {
                if (edit == null || edit.key() == null) throw new IllegalArgumentException("Missing key");
                WireLimits.key(edit.key().storeId(), edit.key().path()); key = edit.key().toKeyRef();
                if (!seen.add(edit.key())) { errors.add(error(key, DUPLICATE_KEY, null)); continue; }
                if (edit.encodedValue() == null || edit.encodedExpected() == null) throw new IllegalArgumentException("Missing value or expected value");
                decoded.add(new ConfigEdit(key, ConfigValues.decode(edit.encodedValue(), WireLimits.MAX_LIST, WireLimits.VALUE_CHARS),
                        ConfigValues.decode(edit.encodedExpected(), WireLimits.MAX_LIST, WireLimits.VALUE_CHARS)));
            } catch (Exception e) { errors.add(error(key, MALFORMED, "Invalid edit encoding")); }
        }
        // Local connections bypass encoding; enforce the byte bound on packet objects as well.
        try { if (new ConfigEditPacket(0, edits).encodedSize() > WireLimits.C2S_BYTES) errors.add(error(null, TOO_MANY, null)); }
        catch (RuntimeException e) { errors.add(error(null, MALFORMED, "Invalid packet")); }
        if (!errors.isEmpty()) return EditResult.rejected(errors);
        SessionMode mode = modeFor(player);
        synchronized (EDIT_LOCK) { return apply(decoded, mode, true, player, false); }
    }

    /** INTEGRATED only for the integrated server's own player; LAN guests are remote sessions. */
    public static SessionMode modeFor(ServerPlayer player) {
        var server = player == null ? null : player.getServer();
        return server != null && server.isSingleplayer() && server.isSingleplayerOwner(player.getGameProfile())
                ? SessionMode.INTEGRATED : SessionMode.REMOTE;
    }

    public static EditResult applyLocal(List<ConfigEdit> edits, SessionMode mode) {
        if (edits == null || mode == null) return EditResult.rejected(MALFORMED, "Missing submission");
        synchronized (EDIT_LOCK) { return apply(edits, mode, false, null, false); }
    }

    /**
     * Runs every check {@link #applyLocal} makes without writing. Returns null when the edits would be accepted,
     * else the rejection, so a save that spans local and server stores can refuse before anything is written.
     */
    public static EditResult checkLocal(List<ConfigEdit> edits, SessionMode mode) {
        if (edits == null || mode == null) return EditResult.rejected(MALFORMED, "Missing submission");
        synchronized (EDIT_LOCK) { return apply(edits, mode, false, null, true); }
    }

    private static EditResult apply(List<ConfigEdit> edits, SessionMode mode, boolean network, ServerPlayer player, boolean dryRun) {
        var catalog = BridgeCatalog.get(); var schemas = catalog.schemas();
        RestartTracker.captureJvmBaseline(ConfigStores.localValues(), schemas);
        List<EditError> errors = new ArrayList<>(); Set<KeyRef> seen = new HashSet<>();
        List<PreparedEdit> prepared = new ArrayList<>(); Map<KeyRef, Object> prospective = new HashMap<>();
        for (ConfigEdit edit : edits) {
            if (edit == null || edit.key() == null) { errors.add(error(null, MALFORMED, "Missing key")); continue; }
            KeyRef key = edit.key();
            if (!seen.add(key)) { errors.add(error(key, DUPLICATE_KEY, null)); continue; }
            ConfigStore store = ConfigStores.get(key.storeId()).orElse(null);
            if (store == null || (network && store.side() == StoreSide.CLIENT)
                    || (!network && mode != SessionMode.DIRECT && store.side() != StoreSide.CLIENT)) {
                errors.add(error(key, UNKNOWN_STORE, null)); continue;
            }
            if (!store.isAvailable()) { errors.add(error(key, STORE_UNAVAILABLE, null)); continue; }
            ConfigNode node = schemas.node(key).orElse(null);
            if (node == null) { errors.add(error(key, UNKNOWN_KEY, null)); continue; }
            if (!node.isEditable() || node.isHidden() || node.type() == NodeType.SECTION) { errors.add(error(key, READ_ONLY, null)); continue; }
            Object value = node.coerce(edit.value());
            if (value == null) { errors.add(error(key, INVALID_VALUE, "Value cannot be represented by this setting")); continue; }
            Invalid invalid;
            try { invalid = node.validate(value); if (invalid == null) invalid = store.validate(key.path(), value); }
            catch (RuntimeException e) { invalid = Invalid.of("buildingbridges.configui.invalid.validator"); }
            if (invalid != null) { errors.add(error(key, INVALID_VALUE, invalid.langKey())); continue; }
            Object old = store.read(key.path());
            // An unreadable current value can be neither conflict-checked nor rolled back.
            if (old == null) { errors.add(error(key, STORE_UNAVAILABLE, null)); continue; }
            if ((network || edit.expected() != null) && !ConfigValues.same(edit.expected(), old)) {
                errors.add(error(key, CONFLICT, "Setting changed since it was read")); continue;
            }
            prospective.put(key, value); prepared.add(new PreparedEdit(key, value, old));
        }
        for (BridgeDef bridge : catalog.bridges()) for (CrossFieldRule rule : bridge.rules()) {
            if (!rule.blocking() || rule.keys().stream().noneMatch(seen::contains)) continue;
            Map<KeyRef, Object> values = new HashMap<>(); boolean known = true;
            for (KeyRef key : rule.keys()) {
                Object value = prospective.containsKey(key) ? prospective.get(key) : ConfigStores.localValues().get(key);
                if (value == null) { known = false; break; } values.put(key, value);
            }
            if (!known) continue;
            boolean valid; try { valid = rule.ok().test(Collections.unmodifiableMap(values)); } catch (RuntimeException e) { valid = false; }
            if (!valid) errors.add(error(null, INVALID_VALUE, rule.english()));
        }
        if (!errors.isEmpty()) return EditResult.rejected(errors);
        if (dryRun) return null;
        var outcome = EditApplier.apply(prepared, id -> ConfigStores.get(id).orElse(null));
        Set<PendingAction> actions = new LinkedHashSet<>(); ApplyTiming worst = ApplyTiming.LIVE;
        for (KeyRef key : outcome.applied()) {
            ConfigNode node = schemas.node(key).orElseThrow(); ConfigStore store = ConfigStores.get(key.storeId()).orElseThrow();
            worst = ApplyTiming.worst(worst, node.timing());
            PendingAction action = PendingAction.of(key, node.timing(), store.side(), mode); if (action != null) actions.add(action);
            PreparedEdit before = prepared.stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
            LogUtils.getLogger().info("[BuildingBridges] config edit by {}: {} {} -> {}",
                    player == null ? "local session" : player.getGameProfile().getName(), key.display(),
                    ConfigValues.display(before.oldValue()), ConfigValues.display(store.read(key.path())));
        }
        for (EditError error : outcome.errors()) if (error.code() == ROLLBACK_FAILED)
            LogUtils.getLogger().warn("[BuildingBridges] config rollback failed: {}", error.key());
        RestartTracker.noteApplied(outcome.applied());
        if (network && !outcome.applied().isEmpty()) ConfigUiServerEvents.markMirrorDirty();
        return new EditResult(outcome.status(), outcome.errors(), outcome.applied(), actions, worst);
    }

    static EditError error(KeyRef key, EditError.Code code, String detail) {
        return new EditError(key, code, detail == null ? null : detail.substring(0, Math.min(256, detail.length())));
    }
    public static List<StoreValuesData> snapshot(Collection<String> storeIds) {
        synchronized (EDIT_LOCK) {
            var schemas = BridgeCatalog.get().schemas();
            RestartTracker.captureJvmBaseline(ConfigStores.localValues(), schemas);
            Collection<String> ids = storeIds == null || storeIds.isEmpty()
                    ? ConfigStores.all().stream().filter(s -> s.side() != StoreSide.CLIENT).map(ConfigStore::id).toList() : storeIds;
            List<StoreValuesData> result = new ArrayList<>();
            for (String id : new LinkedHashSet<>(ids)) {
                ConfigStore store = ConfigStores.get(id).orElse(null);
                if (store != null && store.side() == StoreSide.CLIENT) continue;
                ConfigNode root = store == null || !store.isAvailable() ? null : schemas.store(id).orElse(null);
                // A hand-edited value too large (or unencodable) for the wire is skipped, not thrown mid-encode.
                List<WireValue> values = root == null ? List.of() : root.leaves()
                        .map(node -> wireValue(node.key().path(), store.read(node.key().path())))
                        .filter(Objects::nonNull).toList();
                result.add(new StoreValuesData(id, root != null, root == null ? 0 : schemas.hash(id), values));
            }
            return List.copyOf(result);
        }
    }
    private static WireValue wireValue(List<String> path, Object value) {
        if (value != null && !ConfigValues.encodable(value)) {
            LogUtils.getLogger().warn("[BuildingBridges] config value {} is too large to send; skipped", String.join(".", path));
            return null;
        }
        return new WireValue(path, ConfigValues.encode(value));
    }
}
