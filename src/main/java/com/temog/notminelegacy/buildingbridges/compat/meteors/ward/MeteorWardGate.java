package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import com.temog.notminelegacy.buildingbridges.compat.meteors.MeteorsCompatConfig;
import net.minecraftforge.fml.ModList;

/**
 * Gate for the Sky Ward meteor hooks (Remnant Stars owns the ward, this module only hooks Oh My Meteors).
 * Imports nothing from any bridged mod, so it is safe to load always. The hooks need Remnant Stars and Oh My Meteors;
 * Oh No, More Meteors! and AE2 only add variants, yield items and the sky chest. Whether the Remnant Stars on the
 * class path actually has the Sky Ward API is checked separately by {@link SkyWardBridge} (an older Remnant Stars
 * simply leaves the feature off).
 */
public final class MeteorWardGate {
    public static final String RS_MODID = "remnantstars";
    public static final String OMM_MODID = "ohmymeteors";
    public static final String ONMM_MODID = "ohnomoremeteors";
    public static final String AE2_MODID = "ae2";

    private MeteorWardGate() {}

    /** The mods needed for the veto, sweep, backstop and chest hooks. */
    public static boolean hooksOpen() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(RS_MODID) && mods.isLoaded(OMM_MODID);
    }

    /** The mods needed for the Star Lens highlight registration. */
    public static boolean lensOpen() {
        ModList mods = ModList.get();
        return mods != null && mods.isLoaded(RS_MODID) && mods.isLoaded(AE2_MODID);
    }

    /** At least one of the two halves can run. */
    public static boolean anyOpen() {
        return hooksOpen() || lensOpen();
    }

    public static boolean onmm() {
        return ModList.get() != null && ModList.get().isLoaded(ONMM_MODID);
    }

    public static boolean ae2() {
        return ModList.get() != null && ModList.get().isLoaded(AE2_MODID);
    }

    /** True when the hooks should act right now: mods present, config on and the Remnant Stars API resolved. */
    public static boolean active() {
        return hooksOpen() && MeteorsCompatConfig.meteorWardEnabled() && SkyWardBridge.available();
    }
}
