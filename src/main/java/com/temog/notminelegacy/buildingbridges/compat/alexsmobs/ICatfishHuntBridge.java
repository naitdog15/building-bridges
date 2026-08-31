package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

/**
 * Bridge interface exposing AM EntityCatfish's server-only hunt-cooldown state
 * (added by {@code AMCatfishBridgeMixin}) to {@link AMCatfishHuntMeleeGoal}.
 *
 * Mirrors Naturalist's own Catfish.KillCooldown mechanic (2400 ticks after any melee
 * goal stop, kill or not) — see AMCatfishHuntMeleeGoal's javadoc.
 */
public interface ICatfishHuntBridge {

    int buildingbridges$getHuntCooldown();

    void buildingbridges$setHuntCooldown(int ticks);

    default boolean buildingbridges$hasHuntCooldown() {
        return buildingbridges$getHuntCooldown() > 0;
    }
}
