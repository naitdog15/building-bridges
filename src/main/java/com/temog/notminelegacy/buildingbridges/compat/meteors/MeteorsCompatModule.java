package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.util.List;

import net.minecraftforge.fml.ModList;

/**
 * The Applied Energistics 2 x Oh My Meteors bridge. Active only when the config allows it and EVERY
 * required mod is loaded (see MeteorsCompatPacks). Data-only gating: no AE2/OMM classes are referenced.
 */
public record MeteorsCompatModule(String id, List<String> requiredMods, String dataPackFolder,
                                  String clientPackFolder) {

    public static final MeteorsCompatModule IMPACTS = new MeteorsCompatModule("impacts",
            List.of("ae2", "ohmymeteors"), "meteors_ae2", "meteors_ae2_client");

    /** True when meteors-ae2 compat config is enabled and every required mod is loaded. */
    public static boolean isActive() {
        return IMPACTS.active();
    }

    public boolean active() {
        return MeteorsCompatConfig.isEnabled() && allLoaded();
    }

    public boolean allLoaded() {
        ModList mods = ModList.get();
        if (mods == null) {
            return false;
        }
        for (String modid : requiredMods) {
            if (!mods.isLoaded(modid)) {
                return false;
            }
        }
        return true;
    }

    public String packId() {
        return "buildingbridges/" + dataPackFolder;
    }

    public String clientPackId() {
        return "buildingbridges/" + clientPackFolder;
    }
}
