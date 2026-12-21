package com.temog.notminelegacy.buildingbridges.configui.catalog;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import com.temog.notminelegacy.buildingbridges.configui.store.*;
public interface CatalogSink {
    void store(ConfigStore s);
    void bridge(BridgeDef d);
    void alias(String aliasId,String canonicalId);
}
