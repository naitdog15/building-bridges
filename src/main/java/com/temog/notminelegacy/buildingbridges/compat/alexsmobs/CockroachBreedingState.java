package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

/**
 * Breeding hook: a bred cockroach lays an ootheca at a safe site instead of spawning a baby
 * (see {@link CockroachSpiderEventHandler#onCockroachBred}).
 */
public interface CockroachBreedingState {
    void buildingbridges$queueBredOotheca();
}
