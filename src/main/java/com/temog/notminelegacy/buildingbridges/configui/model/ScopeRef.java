package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record ScopeRef(String storeId,List<String> pathPrefix) {
    public ScopeRef {
        KeyRef k=new KeyRef(storeId,pathPrefix);
        storeId=k.storeId();
        pathPrefix=k.path();
    }
}
