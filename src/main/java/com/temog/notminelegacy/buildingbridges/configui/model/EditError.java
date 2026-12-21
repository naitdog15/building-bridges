package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record EditError(KeyRef key,Code code,String detail) {
    public EditError {
        Objects.requireNonNull(code);
        if(detail!=null&&detail.length()>256)detail=detail.substring(0,256);
    }
    public enum Code {
        NO_PERMISSION,UNKNOWN_STORE,UNKNOWN_KEY,STORE_UNAVAILABLE,INVALID_VALUE,CONFLICT,READ_ONLY,SAVE_FAILED,TOO_MANY,RATE_LIMITED,TIMEOUT,SCHEMA_MISMATCH,DUPLICATE_KEY,MALFORMED,ROLLBACK_FAILED
    }
    public String langKey() {
        return "buildingbridges.configui.error."+code.name().toLowerCase(Locale.ROOT);
    }
}
