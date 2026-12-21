package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
public final class BridgeFilter {
    private BridgeFilter() {
    }
    public static List<BridgeDef> filter(List<BridgeDef> all,String query,BridgeGroup groupOrNull,Function<BridgeDef,String> localisedName) {
        String q=query==null?"":query.trim().toLowerCase(Locale.ROOT);
        return all.stream().filter(d->groupOrNull==null||d.group()==groupOrNull).filter(d->q.isEmpty()||Stream.concat(Stream.of(localisedName.apply(d),d.displayName(),d.id(),d.summary()),Stream.concat(d.aliases().stream(),d.requiredMods().stream())).filter(Objects::nonNull).anyMatch(s->s.toLowerCase(Locale.ROOT).contains(q))).toList();
    }
}
