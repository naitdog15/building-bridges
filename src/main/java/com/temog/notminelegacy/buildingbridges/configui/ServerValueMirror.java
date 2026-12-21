package com.temog.notminelegacy.buildingbridges.configui;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
public final class ServerValueMirror {
    public enum Readiness {
        LOCAL,AWAITING,READY
    }
    private record State(Readiness readiness,Map<KeyRef,Object> values,Map<String,Boolean> latches) {
    }
    private static volatile State state=new State(Readiness.LOCAL,Map.of(),Map.of());
    private ServerValueMirror() {
    }
    public static Readiness readiness() {
        return state.readiness;
    }
    public static void awaitRemote() {
        state=new State(Readiness.AWAITING,Map.of(),Map.of());
    }
    public static void replace(Map<KeyRef,Object> values,Map<String,Boolean> latches) {
        Map<KeyRef,Object> copy=new LinkedHashMap<>();
        values.forEach((k,v)-> {
            Objects.requireNonNull(k);if(v!=null)copy.put(k,ConfigValues.decode(ConfigValues.encode(v)));
        });
        state=new State(Readiness.READY,Map.copyOf(copy),Map.copyOf(latches));
    }
    public static void clear() {
        state=new State(Readiness.LOCAL,Map.of(),Map.of());
    }
    public static Optional<Object> get(KeyRef k) {
        return Optional.ofNullable(state.values.get(k));
    }
    public static Optional<Boolean> latch(String id) {
        return Optional.ofNullable(state.latches.get(id));
    }
}
