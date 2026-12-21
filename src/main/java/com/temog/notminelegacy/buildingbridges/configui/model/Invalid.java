package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record Invalid(String langKey, List<Object> args) {
    public Invalid {
        Objects.requireNonNull(langKey);
        args = List.copyOf(args);
    }
    public static Invalid of(String langKey, Object... args) {
        return new Invalid(langKey, Arrays.asList(args));
    }
}
