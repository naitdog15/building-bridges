package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record MasterSpec(MasterMode mode,List<MasterKey> keys,ApplyTiming timing,String note) {
    public MasterSpec {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(timing);
        keys=List.copyOf(keys);
        if(mode==MasterMode.NONE?!keys.isEmpty():keys.isEmpty())throw new IllegalArgumentException("Invalid master keys");
        if(mode==MasterMode.SINGLE_KEY&&keys.size()!=1)throw new IllegalArgumentException("Single master requires one key");
        if(keys.stream().map(MasterKey::key).distinct().count()!=keys.size())throw new IllegalArgumentException("Duplicate master key");
    }
    public static MasterSpec single(KeyRef key,ApplyTiming timing) {
        return new MasterSpec(MasterMode.SINGLE_KEY,List.of(MasterKey.bool(key)),timing,null);
    }
    public static MasterSpec allOf(ApplyTiming timing,MasterKey... keys) {
        return new MasterSpec(MasterMode.ALL_OF,List.of(keys),timing,null);
    }
    public static MasterSpec none(String reason) {
        return new MasterSpec(MasterMode.NONE,List.of(),ApplyTiming.LIVE,Objects.requireNonNull(reason));
    }
    public MasterSpec withNote(String note) {
        return new MasterSpec(mode,keys,timing,note);
    }
}
