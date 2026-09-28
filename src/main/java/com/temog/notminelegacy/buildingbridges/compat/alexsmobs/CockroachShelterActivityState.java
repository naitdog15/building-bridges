package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

/**
 * Whether BB's own per-tick cockroach logic already owns — or is about to claim — this game
 * tick's navigation target.
 *
 * <p>{@code EntityCockroach.tick()} carries two BB {@code @Inject}s that call
 * {@code getNavigation().moveTo(...)} directly, outside the goal selector: a HEAD inject
 * (ootheca-site seeking, while egg-ready) and a RETURN inject (emergency-container shelter,
 * light-flee shelter). {@link CockroachDarknessGuiderGoal} checks this before setting its own
 * navigation target — the RETURN-tick logic runs after the goal selector and would otherwise
 * just overwrite the goal's target next tick (wasted scan+path work), while the HEAD-tick
 * ootheca seek runs before the goal selector and would otherwise have its own target clobbered
 * by the goal on the very same tick (a real bug, not just waste). One cheap, already-memoized
 * check covers both directions.
 */
public interface CockroachShelterActivityState {
    boolean buildingbridges$isPursuingBbShelterOrSite();
}
