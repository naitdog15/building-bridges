package com.temog.notminelegacy.buildingbridges.compat.dunes;

import java.util.List;

import net.minecraft.network.chat.Component;

/**
 * One foreign mod that BB hosts inside The Dunes. Modules mount only when both
 * thedunes and the foreign mod are loaded (see DunesCompatPacks).
 */
public record DunesCompatModule(String id, String modid, String pinnedVersion, String packFolder,
                                Component title, DunesCompatHooks hooks) {

    public static final String DUNES_MODID = "thedunes";

    public static final List<DunesCompatModule> ALL = List.of(
            new DunesCompatModule("dnl", "dungeonnowloading", "2.2", "dunes_dnl",
                    Component.literal("Not Mine Legacy: Dunes x Dungeons Now Loading"), DunesCompatHooks.NONE),
            new DunesCompatModule("coy", "call_of_yucutan", "1.0.13", "dunes_coy",
                    Component.literal("Not Mine Legacy: Dunes x Call of Yucatan"), DunesCompatHooks.NONE),
            new DunesCompatModule("ntrials", "ntrials", "1.8.0", "dunes_ntrials",
                    Component.literal("Not Mine Legacy: Dunes x New Trails"), DunesCompatHooks.NONE),
            new DunesCompatModule("vb", "vanillabackport", "1.2.1", "dunes_vb",
                    Component.literal("Not Mine Legacy: Dunes x Vanilla Backport"), DunesCompatHooks.NONE));

    /** Exact match, or pinned followed by '.', '-' or '+' ("2.2" accepts "2.2.1", not "2.20"). */
    public boolean versionMatches(String actual) {
        if (actual == null) {
            return false;
        }
        return actual.equals(pinnedVersion)
                || actual.startsWith(pinnedVersion + ".")
                || actual.startsWith(pinnedVersion + "-")
                || actual.startsWith(pinnedVersion + "+");
    }

    public String packId() {
        return "buildingbridges/dunes_" + id;
    }
}
