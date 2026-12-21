package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record KeyRef(String storeId, List<String> path) {
    public KeyRef {
        Objects.requireNonNull(storeId);
        if (storeId.isBlank()) throw new IllegalArgumentException("Empty store id");
        path = List.copyOf(path);
        if (path.stream().anyMatch(String::isEmpty)) throw new IllegalArgumentException("Empty path segment");
    }
    public static KeyRef of(String storeId, String dotted) {
        Objects.requireNonNull(dotted);
        return new KeyRef(storeId, dotted.isEmpty() ? List.of() : Arrays.asList(dotted.split("\\.", -1)));
    }
    public String display() {
        return storeId + "#" + String.join(".", path);
    }
    public boolean startsWith(String storeId, List<String> prefix) {
        return this.storeId.equals(storeId) && path.size() >= prefix.size() && path.subList(0,prefix.size()).equals(prefix);
    }
}
