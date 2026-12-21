package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record PreparedEdit(KeyRef key,Object newValue,Object oldValue) {
    public PreparedEdit {
        Objects.requireNonNull(key);
        newValue=ConfigValues.decode(ConfigValues.encode(newValue));
        oldValue=ConfigValues.decode(ConfigValues.encode(oldValue));
    }
}
