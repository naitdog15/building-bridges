package com.temog.notminelegacy.buildingbridges;

/**
 * Implemented by Shiba (via ShibaArmorMixin) to expose a server→client synced
 * crack level (0=NONE, 1=LOW, 2=MEDIUM, 3=HIGH) without relying on the
 * equipment damage sync, which Minecraft skips for non-players.
 */
public interface ShibaWolfArmorData {
    int buildingbridges$getWolfArmorCrack();
    void buildingbridges$setWolfArmorCrack(int ordinal);
}
