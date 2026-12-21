package com.temog.notminelegacy.buildingbridges.configui.net;
import java.util.List;
import java.util.Objects;
public record WireValue(List<String> path, String encoded) {
    public WireValue { path = List.copyOf(path); Objects.requireNonNull(encoded); }
}
