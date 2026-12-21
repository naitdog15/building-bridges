package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record MasterKey(KeyRef key,Object onValue,Object offValue) {
    public MasterKey {
        Objects.requireNonNull(key);
        Objects.requireNonNull(onValue);
        Objects.requireNonNull(offValue);
        onValue=ConfigValues.decode(ConfigValues.encode(onValue));
        offValue=ConfigValues.decode(ConfigValues.encode(offValue));
        if(ConfigValues.same(onValue,offValue))throw new IllegalArgumentException("Identical master values");
    }
    public static MasterKey bool(KeyRef k) {
        return new MasterKey(k,true,false);
    }
}
