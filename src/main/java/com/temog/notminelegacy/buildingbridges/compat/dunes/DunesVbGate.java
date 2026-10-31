package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.blackgear.platform.core.util.config.ConfigBuilder;
import com.blackgear.vanillabackport.core.VanillaBackport;
import net.minecraftforge.fml.ModList;

/**
 * Gate for the Vanilla Backport overworld Sulfur Caves suppression (see
 * {@code VBSulfurCavesOverworldMixin}). Fail-open: any problem returns false (VB unchanged).
 */
public final class DunesVbGate {
    private DunesVbGate() {}

    /** True when VB's overworld Sulfur Caves should be suppressed (Dunes "vb" module active). */
    public static boolean overworldSulfurDisabled() {
        try {
            ModList ml = ModList.get();
            return ml != null && ml.isLoaded("thedunes") && ml.isLoaded("vanillabackport")
                    && DunesCompatConfig.isEnabled("vb");
        } catch (Throwable t) {
            return false;
        }
    }

    /** Shared mixin handler body: FALSE for hasSulfurCaves when gated, else the original value. */
    public static Object filter(ConfigBuilder.ConfigValue<?> receiver,
                                java.util.function.Function<ConfigBuilder.ConfigValue<?>, Object> original) {
        try {
            if (receiver == VanillaBackport.COMMON_CONFIG.hasSulfurCaves && overworldSulfurDisabled()) {
                return Boolean.FALSE;
            }
        } catch (Throwable ignored) {
            // fail-open
        }
        return original.apply(receiver);
    }
}
