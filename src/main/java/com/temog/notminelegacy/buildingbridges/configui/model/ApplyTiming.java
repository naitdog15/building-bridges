package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public enum ApplyTiming {
    LIVE, NEXT_SPAWN, NEXT_LOGIN, NEW_CHUNKS, RESOURCE_RELOAD, DATAPACK_RELOAD, WORLD_RELOAD, RESTART;
    public boolean needsAction() {
        return this != LIVE;
    }
    public String langKey() {
        return "buildingbridges.configui.timing." + name().toLowerCase(Locale.ROOT);
    }
    public static ApplyTiming worst(ApplyTiming a, ApplyTiming b) {
        Objects.requireNonNull(a);
        Objects.requireNonNull(b);
        return a.ordinal() >= b.ordinal() ? a : b;
    }
}
