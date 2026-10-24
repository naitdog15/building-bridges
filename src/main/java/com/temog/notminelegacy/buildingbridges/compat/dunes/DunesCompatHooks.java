package com.temog.notminelegacy.buildingbridges.compat.dunes;

/**
 * Hook point for later Dunes cross-compat work (enemies, themes, blocks).
 * No behaviour yet.
 */
public interface DunesCompatHooks {
    DunesCompatHooks NONE = new DunesCompatHooks() {};

    default void onCommonSetup(DunesCompatModule module) {}
}
