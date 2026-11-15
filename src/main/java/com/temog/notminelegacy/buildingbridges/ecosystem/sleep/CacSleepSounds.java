package com.temog.notminelegacy.buildingbridges.ecosystem.sleep;

import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;

import net.minecraft.sounds.SoundEvent;

/**
 * Lookup for the BB sleep sound events {@code buildingbridges:<set>.sleep.<kind>}.
 *
 * <p>Sets: the CAC mobs {@code cac.<mob>} (ferret, red_panda, otter, shima_enaga, snail; kinds settle,
 * breath, rare, wake, and water_lap for the otter only) and the Alex's Mobs / Naturalist native sleepers
 * from {@link NativeSleepCatalog#soundSets()} ({@code nat.lion}, {@code am.tiger}, ...; kinds settle, breath,
 * rare, wake). The events themselves are registered in {@link VariantSoundRegistry}. This class has no
 * {@code net.minecraft.client} imports, so it is safe on a dedicated server. (The class name is historical:
 * it started CAC-only.)
 */
public final class CacSleepSounds {
    private CacSleepSounds() {}

    /** CAC event {@code cac.<mob>.sleep.<kind>}, or {@code null} for an unknown pair or before registration. */
    public static SoundEvent get(String mob, String kind) {
        if (mob == null || kind == null) {
            return null;
        }
        return VariantSoundRegistry.getCacSleep(mob, kind);
    }

    /** Event {@code <set>.sleep.<kind>} for any registered set ("cac.ferret", "am.tiger", ...), or null. */
    public static SoundEvent getForSet(String set, String kind) {
        if (set == null || kind == null) {
            return null;
        }
        return VariantSoundRegistry.getSleep(set, kind);
    }
}
