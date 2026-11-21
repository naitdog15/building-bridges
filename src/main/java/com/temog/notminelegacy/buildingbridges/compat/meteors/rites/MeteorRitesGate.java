package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import net.minecraftforge.fml.ModList;

/**
 * Gate for the Remnant Stars meteor rites. Imports nothing from any bridged mod, so it is safe to load always.
 * The rites need Remnant Stars and Oh My Meteors; Oh No, More Meteors! only unlocks the variant meteors.
 * Deliberately NOT tied to MeteorsCompatModule.isActive(), which also requires AE2.
 */
public final class MeteorRitesGate {
    /** The id Remnant Stars recipes use in their "handler" field. */
    public static final String HANDLER_ID = "buildingbridges:meteor";

    // buildingbridges:komit_kitty - reserved for a future Komit Kitty rite (R10). It would call ONMM KittyShowers.start; read the live signature first. Not built.

    private MeteorRitesGate() {}

    public static boolean isOpen() {
        ModList mods = ModList.get();
        return mods.isLoaded("remnantstars") && mods.isLoaded("ohmymeteors");
    }

    public static boolean onmm() {
        return ModList.get().isLoaded("ohnomoremeteors");
    }
}
