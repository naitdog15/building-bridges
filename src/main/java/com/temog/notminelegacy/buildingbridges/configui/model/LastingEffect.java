package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record LastingEffect(String english,boolean permanent,ApplyTiming undoneBy) {
    public LastingEffect {
        Objects.requireNonNull(english);
        if(permanent&&undoneBy!=null||!permanent&&undoneBy==null)throw new IllegalArgumentException("Invalid lasting effect timing");
    }
}
