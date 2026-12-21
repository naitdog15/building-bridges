package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class ConfigWriteException extends Exception {
    private final List<List<String>> leftChanged;
    public ConfigWriteException(String msg,Throwable cause,List<List<String>> leftChanged) {
        super(msg,cause);
        this.leftChanged=leftChanged.stream().map(List::copyOf).toList();
    }
    public List<List<String>> leftChanged() {
        return leftChanged;
    }
}
