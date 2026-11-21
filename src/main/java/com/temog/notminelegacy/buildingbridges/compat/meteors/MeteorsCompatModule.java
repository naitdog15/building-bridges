package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.util.List;

import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Applied Energistics 2 x Oh My Meteors bridge. Active only when the config allows it and EVERY
 * required mod is loaded (see MeteorsCompatPacks). Data-only gating: no AE2/OMM classes are referenced.
 */
public record MeteorsCompatModule(String id, List<String> requiredMods, String dataPackFolder,
                                  String clientPackFolder) {

    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsCompatModule.class);

    /** Version the compat was built and checked against. "15.4" accepts 15.4.11 but not 15.40. */
    public static final String PINNED_AE2 = "15.4";
    public static final String PINNED_OMM = "1.5-1.6";

    private static boolean versionsChecked;

    public static final MeteorsCompatModule IMPACTS = new MeteorsCompatModule("impacts",
            List.of("ae2", "ohmymeteors"), "meteors_ae2", "meteors_ae2_client");

    /** True when meteors-ae2 compat config is enabled and every required mod is loaded. */
    public static boolean isActive() {
        return IMPACTS.active();
    }

    public boolean active() {
        // allLoaded() first: the config file is read (and written if missing) only when both mods are installed.
        return allLoaded() && MeteorsCompatConfig.isEnabled();
    }

    public boolean allLoaded() {
        ModList mods = ModList.get();
        if (mods == null) {
            return false;
        }
        for (String modid : requiredMods) {
            if (!mods.isLoaded(modid)) {
                return false;
            }
        }
        return true;
    }

    /** Pack id of the server data pack (also the id used in the pack repository). */
    public String packId() {
        return "buildingbridges/" + dataPackFolder;
    }

    /** Pack id of the client resource pack. */
    public String clientPackId() {
        return "buildingbridges/" + clientPackFolder;
    }

    /** Oh My Meteors 1.5.x or 1.6.x (1.6.0 is what the rites, the ONMM look hooks and Gate G are verified on). */
    public static boolean ommMatches(String actual) {
        return versionMatches("1.5", actual) || versionMatches("1.6", actual);
    }

    /** Exact match, or pinned followed by '.', '-' or '+' ("15.4" accepts "15.4.11", not "15.40"). Same rule as the Dunes modules. */
    public static boolean versionMatches(String pinned, String actual) {
        if (actual == null) {
            return false;
        }
        return actual.equals(pinned)
                || actual.startsWith(pinned + ".")
                || actual.startsWith(pinned + "-")
                || actual.startsWith(pinned + "+");
    }

    /** The version string the loader reports for a mod, or "unknown". */
    public static String versionOf(String modid) {
        ModList mods = ModList.get();
        if (mods == null) {
            return "unknown";
        }
        return mods.getModContainerById(modid)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
    }

    /**
     * Reads both mod versions into MeteorsStatus and compares them with the pins. Warn only: a mismatch
     * logs one WARN and clears MeteorsStatus.versionOk, but never deactivates the module (the real
     * AE2 version string has not been read from a log yet). Runs its work once; later calls do nothing.
     */
    public static synchronized void checkVersions() {
        if (versionsChecked) {
            return;
        }
        versionsChecked = true;
        try {
            String ae2 = versionOf("ae2");
            String omm = versionOf("ohmymeteors");
            MeteorsStatus.ae2Version = ae2;
            MeteorsStatus.ommVersion = omm;
            boolean ok = versionMatches(PINNED_AE2, ae2) && ommMatches(omm);
            MeteorsStatus.versionOk = ok;
            if (!ok && !MeteorsCompatConfig.ignoreVersionPin()) {
                LOGGER.warn("[BuildingBridges] Meteors compat was built for Applied Energistics 2 {} and Oh My Meteors {}, "
                                + "but found ae2 '{}' and ohmymeteors '{}'. Continuing anyway (version pin is warn-only for now); "
                                + "set ignoreVersionPin=true in buildingbridges-meteors-compat.properties to silence this.",
                        PINNED_AE2, PINNED_OMM, ae2, omm);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Meteors compat version check failed; continuing", e);
        }
    }
}
