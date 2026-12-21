package com.temog.notminelegacy.buildingbridges.configui.model;

import java.util.Objects;

public record MasterView(MasterState configured, MasterState effective, boolean awaitingAction, boolean lastingEffects) {
    public MasterView {
        Objects.requireNonNull(configured);
        Objects.requireNonNull(effective);
    }
}
