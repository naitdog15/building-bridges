package com.temog.notminelegacy.buildingbridges.configui;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.catalog.SchemaResolver;
import java.util.*;
import java.util.concurrent.CompletableFuture;
public interface ConfigSession extends AutoCloseable {
    SessionMode mode();
    ValueSource values();
    EditPermission permission(StoreSide side);
    boolean isModPresent(String modId);
    boolean isStoreAvailable(String storeId);
    SchemaResolver schemas();
    Set<PendingAction> pendingActions();
    Optional<Boolean> latch(String latchId);
    MasterView master(BridgeDef d);
    CompletableFuture<EditResult> submit(List<ConfigEdit> edits);
    void refresh();
    void addListener(Runnable onChange);
    void removeListener(Runnable onChange);
    void close();
}
