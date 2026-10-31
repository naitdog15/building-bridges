package com.temog.notminelegacy.buildingbridges.compat.aethercertus;

import com.temog.notminelegacy.buildingbridges.compat.dunes.DunesCompatConfig;

import net.minecraftforge.fml.ModList;

/**
 * Gate for the aether_certus module (certus quartz ores in Aether holystone). Active only when both
 * Applied Energistics 2 and The Aether are loaded and the {@code aether_certus.enabled} kill switch
 * is not false. The switch is read through {@link DunesCompatConfig#isEnabled(String)} (missing key
 * = true, fail-open), so users may add {@code aether_certus.enabled=false} to
 * {@code config/buildingbridges-dunes-compat.properties}; the key is not auto-written.
 */
public final class AetherCertusConfig {
    public static final String MODULE_ID = "aether_certus";

    private AetherCertusConfig() {}

    /** True when ae2 and aether are both loaded and the kill switch has not been turned off. */
    public static boolean isEnabled() {
        ModList mods = ModList.get();
        return mods != null
                && mods.isLoaded("ae2")
                && mods.isLoaded("aether")
                && DunesCompatConfig.isEnabled(MODULE_ID);
    }
}
