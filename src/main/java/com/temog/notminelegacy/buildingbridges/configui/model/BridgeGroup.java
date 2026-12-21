package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.Locale;
public enum BridgeGroup {
    CREATURES, WORLD, ITEMS, SURVIVAL, VISUALS, DATA_PACKS, FRAMEWORKS, FIXES;
    public String langKey() {
        return "buildingbridges.configui.group." + name().toLowerCase(Locale.ROOT);
    }
}
