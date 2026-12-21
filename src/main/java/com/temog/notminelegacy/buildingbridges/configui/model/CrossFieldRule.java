package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Predicate;
public record CrossFieldRule(List<KeyRef> keys,Predicate<Map<KeyRef,Object>> ok,String english,boolean blocking) {
    public CrossFieldRule {
        keys=List.copyOf(keys);
        Objects.requireNonNull(ok);
        Objects.requireNonNull(english);
    }
    public static CrossFieldRule warn(String en,Predicate<Map<KeyRef,Object>> p,KeyRef... k) {
        return new CrossFieldRule(List.of(k),p,en,false);
    }
    public static CrossFieldRule block(String en,Predicate<Map<KeyRef,Object>> p,KeyRef... k) {
        return new CrossFieldRule(List.of(k),p,en,true);
    }
}
