package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.catalog.SchemaResolver;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.ConfigStores;
import java.util.*;

public final class RestartTracker {
    private RestartTracker() {}
    private record Baseline(Object value, ApplyTiming timing, StoreSide side) {}
    private static final Map<KeyRef, Baseline> JVM = new LinkedHashMap<>(), SERVER = new LinkedHashMap<>(), RESOURCES = new LinkedHashMap<>();
    public static synchronized void captureJvmBaseline(ValueSource current, SchemaResolver schemas) {
        for (var store : ConfigStores.all()) schemas.store(store.id()).ifPresent(root -> root.leaves().forEach(node -> {
            Map<KeyRef, Baseline> target = node.timing() == ApplyTiming.RESTART ? JVM
                    : node.timing() == ApplyTiming.RESOURCE_RELOAD && store.side() == StoreSide.CLIENT ? RESOURCES : null;
            if (target != null) {
                Object value = current.get(node.key());
                if (value != null) target.putIfAbsent(node.key(), new Baseline(value, node.timing(), store.side()));
            }
        }));
    }
    public static synchronized void captureServerBaseline(ValueSource current, SchemaResolver schemas) {
        SERVER.clear(); captureJvmBaseline(current, schemas);
        for (var store : ConfigStores.all()) if (store.side() != StoreSide.CLIENT)
            schemas.store(store.id()).ifPresent(root -> root.leaves().forEach(node -> {
                if (node.timing() == ApplyTiming.WORLD_RELOAD || node.timing() == ApplyTiming.DATAPACK_RELOAD) {
                    Object value = current.get(node.key());
                    if (value != null) SERVER.put(node.key(), new Baseline(value, node.timing(), store.side()));
                }
            }));
    }
    public static synchronized void acknowledge(ApplyTiming timing, ValueSource current) {
        if (timing != ApplyTiming.DATAPACK_RELOAD && timing != ApplyTiming.RESOURCE_RELOAD) return;
        Map<KeyRef, Baseline> map = timing == ApplyTiming.RESOURCE_RELOAD ? RESOURCES : SERVER;
        map.replaceAll((key, old) -> {
            Object value = current.get(key);
            return old.timing() == timing && value != null ? new Baseline(value, old.timing(), old.side()) : old;
        });
    }
    public static synchronized void resetServer() { SERVER.clear(); }
    public static void noteApplied(List<KeyRef> applied) { /* Pending state is derived from the baseline on every query. */ }
    public static synchronized Set<PendingAction> pending(SessionMode viewerMode) {
        Set<PendingAction> result = new LinkedHashSet<>(); ValueSource current = ConfigStores.localValues();
        for (var map : List.of(JVM, SERVER, RESOURCES)) map.forEach((key, old) -> {
            Object value = current.get(key);
            if (value != null && !ConfigValues.same(old.value(), value)) {
                PendingAction action = PendingAction.of(key, old.timing(), old.side(), viewerMode);
                if (action != null) result.add(action);
            }
        });
        return Set.copyOf(result);
    }
}
