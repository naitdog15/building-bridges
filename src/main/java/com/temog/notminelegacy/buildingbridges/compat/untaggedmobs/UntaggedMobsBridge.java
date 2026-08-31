package com.temog.notminelegacy.buildingbridges.compat.untaggedmobs;

import net.minecraftforge.fml.ModList;

/**
 * Workspace root for the UNTAGGED MOBS x Twilight Forest final-castle extension.
 * Decompiled UM source lives at {@code reference/UntaggedMobs-1.0.0/} (see
 * {@code reference/UntaggedMobs-1.0.0/analysis/} for the extracted design notes and
 * {@code docs/um-final-castle-design.md} for the assembled design doc). No behavior lives
 * here yet — this is just the mod-presence check the rest of the bridge will build on.
 */
public final class UntaggedMobsBridge {
    public static final String MODID = "untagged_mobs";

    private static Boolean loaded;

    private UntaggedMobsBridge() {}

    public static boolean isLoaded() {
        if (loaded == null) {
            loaded = ModList.get().isLoaded(MODID);
        }
        return loaded;
    }
}
