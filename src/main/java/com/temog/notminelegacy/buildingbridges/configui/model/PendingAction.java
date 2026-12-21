package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record PendingAction(KeyRef key,ApplyTiming timing,ActionScope scope) {
    public PendingAction {
        Objects.requireNonNull(key);
        Objects.requireNonNull(timing);
        Objects.requireNonNull(scope);
    }
    public static PendingAction of(KeyRef key,ApplyTiming timing,StoreSide side,SessionMode mode) {
        Objects.requireNonNull(side);
        Objects.requireNonNull(mode);
        ActionScope scope=switch(timing) {
            case RESTART->side==StoreSide.CLIENT||mode!=SessionMode.REMOTE?ActionScope.GAME:ActionScope.SERVER;
            case WORLD_RELOAD->ActionScope.WORLD;
            case DATAPACK_RELOAD->ActionScope.DATAPACKS;
            case RESOURCE_RELOAD->ActionScope.RESOURCES;
            default->null;
        };
        return scope==null?null:new PendingAction(key,timing,scope);
    }
}
