package com.temog.notminelegacy.buildingbridges.ecosystem;

/**
 * Implemented by the small CAC adapter mixins (ferret, red panda, dumbo) so the generic sleep goal can
 * drive a mob's NATIVE sleeping/resting state without importing any CAC class. When a mob does not
 * implement this, {@code EcosystemSleepVisualSupport} falls back to the vanilla sitting-pose flag.
 *
 * <p>Server side only. {@code bb$setSleepVisual(false)} must be safe to call at any time (including when
 * the visual was never set).
 */
public interface EcosystemSleepVisual {

    /** Turn the mob's native sleep visual on or off. */
    void bb$setSleepVisual(boolean on);

    /** True while the native sleep visual is on. */
    boolean bb$isSleepVisual();
}
