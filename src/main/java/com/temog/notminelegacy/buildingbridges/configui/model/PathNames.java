package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class PathNames {
    private PathNames() {
    }
    public static String humanise(String key) {
        Objects.requireNonNull(key);
        if(key.indexOf(' ')>=0)return key;
        String s=key.replaceAll("([A-Z]+)([A-Z][a-z])","$1 $2").replaceAll("([a-z0-9])([A-Z])","$1 $2").replace('_',' ').replace('-',' ').trim().replaceAll(" +"," ").toLowerCase(Locale.ROOT);
        return s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    public static String optionLangKey(String bridgeId,List<String> path) {
        return "buildingbridges.configui.option."+bridgeId+"."+String.join(".",path);
    }
}
