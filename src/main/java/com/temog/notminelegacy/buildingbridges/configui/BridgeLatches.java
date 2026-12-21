package com.temog.notminelegacy.buildingbridges.configui;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
public final class BridgeLatches {
    private static final Map<String,Boolean> ACTIVE=new ConcurrentHashMap<>();
    private BridgeLatches() {
    }
    public static void record(String latchId,boolean active) {
        ACTIVE.put(Objects.requireNonNull(latchId),active);
    }
    public static Optional<Boolean> active(String latchId) {
        return Optional.ofNullable(ACTIVE.get(latchId));
    }
    public static Map<String,Boolean> all() {
        return Map.copyOf(ACTIVE);
    }
}
