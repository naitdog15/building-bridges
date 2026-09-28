package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

/**
 * The cockroach's ground-truth locomotion mode. Exactly one is active at a time; {@code WALK} is
 * the default and the only mode any existing BB logic (burrow, container, guider, ootheca, light
 * and emergency shelter, pheromone flee) ever runs in. See {@code PLAN.md}'s "Shared foundation"
 * section (cockroach-behaviours-2026-09-27) for the full veto/continue/drop rules that gate the
 * other two.
 */
public enum CockroachMoveMode {
    WALK,
    CLIMB,
    FLY
}
