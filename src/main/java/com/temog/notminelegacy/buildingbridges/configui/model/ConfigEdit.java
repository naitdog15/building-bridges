package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record ConfigEdit(KeyRef key,Object value,Object expected) {
    public ConfigEdit {
        Objects.requireNonNull(key);
        value=ConfigValues.decode(ConfigValues.encode(value));
        expected=ConfigValues.decode(ConfigValues.encode(expected));
    }
}
