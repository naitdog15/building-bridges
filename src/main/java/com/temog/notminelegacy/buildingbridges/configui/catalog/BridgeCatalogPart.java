package com.temog.notminelegacy.buildingbridges.configui.catalog;
import java.util.List;
public interface BridgeCatalogPart {
    default List<NewSpec> newSpecs() {
        return List.of();
    }
    void contribute(CatalogSink sink);
}
