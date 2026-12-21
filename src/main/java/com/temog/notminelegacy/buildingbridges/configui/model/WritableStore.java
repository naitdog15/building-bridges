package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public interface WritableStore {
    String id();
    Object read(List<String> path);
    void write(LinkedHashMap<List<String>,Object> values)throws ConfigWriteException;
}
