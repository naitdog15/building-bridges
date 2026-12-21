package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class MapValueSource implements ValueSource {
    private final Map<KeyRef,Object> values=new LinkedHashMap<>();
    public MapValueSource(Map<KeyRef,Object> m) {
        putAll(m);
    }
    public synchronized Object get(KeyRef k) {
        return values.get(k);
    }
    public synchronized void put(KeyRef k,Object v) {
        Objects.requireNonNull(k);
        if(v==null)values.remove(k);
        else values.put(k,ConfigValues.decode(ConfigValues.encode(v)));
    }
    public synchronized void putAll(Map<KeyRef,Object> m) {
        m.forEach(this::put);
    }
    public synchronized Map<KeyRef,Object> asMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }
}
