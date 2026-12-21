package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class RestartHeuristic {
    private RestartHeuristic() {
    }
    public static ApplyTiming fromComment(String comment,ApplyTiming fallback) {
        Objects.requireNonNull(fallback);
        if(comment==null)return fallback;
        String c=comment.toLowerCase(Locale.ROOT);
        if(has(c,"restart","next start","game start","next server start"))return ApplyTiming.RESTART;
        if(has(c,"/reload","datapack"))return ApplyTiming.DATAPACK_RELOAD;
        if(has(c,"world load","rejoin"))return ApplyTiming.WORLD_RELOAD;
        if(has(c,"new chunks"))return ApplyTiming.NEW_CHUNKS;
        if(has(c,"f3+t","resource reload"))return ApplyTiming.RESOURCE_RELOAD;
        if(has(c,"newly spawned","new mobs"))return ApplyTiming.NEXT_SPAWN;
        return fallback;
    }
    private static boolean has(String s,String... terms) {
        return Arrays.stream(terms).anyMatch(s::contains);
    }
}
