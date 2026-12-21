package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
public interface ConfigStore extends WritableStore {
    StoreSide side();
    String displayFile();
    boolean isAvailable();
    ConfigNode rawSchema();
    Invalid validate(List<String> path,Object normalisedValue);
}
