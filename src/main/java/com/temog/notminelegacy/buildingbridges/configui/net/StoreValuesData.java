package com.temog.notminelegacy.buildingbridges.configui.net;
import java.util.List;
import java.util.Objects;
public record StoreValuesData(String storeId, boolean available, long schemaHash, List<WireValue> values) {
    public StoreValuesData { Objects.requireNonNull(storeId); values = List.copyOf(values); }
}
