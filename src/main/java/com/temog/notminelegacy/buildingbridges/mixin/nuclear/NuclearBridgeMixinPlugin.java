package com.temog.notminelegacy.buildingbridges.mixin.nuclear;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import com.temog.notminelegacy.compat.EarlyModCheck;

/**
 * Gate for the nuclear bridges' mixin config. Every mixin names the mods it needs: the merge mixins (Enlightend's
 * radiation procedures, the radiation overlay, the creative gate) need Create Nuclear and Enlightend, the weave
 * mixins (everything under {@code weave.}) need Create Nuclear and Oh No, More Meteors!. A mixin applies only when
 * all of its mods are loaded; a mixin that is not listed here never applies.
 */
public final class NuclearBridgeMixinPlugin implements IMixinConfigPlugin {
    /**
     * Mixin priority of every mixin in this config. The Enlightend bugfix mod (enlightendbugfix) injects its own
     * cancelling HEAD handlers into the same procedures and overlays (emission, depleted irradium, the player dose
     * tick, the inventory scan, the three overlays) at the default priority 1000. Lower priorities are applied
     * first, and the HEAD handler applied first runs first. Without this the order follows mod load order: the
     * bridge won on a dedicated server and lost on a client with JEI, where Enlightend's radiation then stayed on.
     * At 500 the bridge's handlers always run first: active, they cancel before the bugfix versions run; switched
     * off, they fall through to them.
     */
    public static final int PRIORITY = 500;

    private static final String CN = "createnuclear";
    private static final String EL = "enlightened_end";
    private static final String ONMM = "ohnomoremeteors";
    private static final String[] MERGE = {CN, EL};
    private static final String[] WEAVE = {CN, ONMM};
    /** Mixin name relative to this config's package, to the mods it needs. Names under {@code weave.} are listed too. */
    private static final Map<String, String[]> REQUIRES = new HashMap<>();
    private static final String MARKER = "mixin.nuclear.";

    static {
        for (String name : new String[] {"DepletedIrradiumProcedureMixin", "GlowgourdSliceProcedureMixin",
                "NuclearBombProcedureMixin", "RadiationCapabilityMixin", "RadiationDoseTickMixin",
                "RadiationEmissionProcedureMixin", "RadioactiveItemsProcedureMixin", "client.RadiationOverlayMixin"}) {
            REQUIRES.put(name, MERGE);
        }
        for (String name : new String[] {"weave.ReactorControllerStateMixin", "weave.RadiationCarryMixin",
                "weave.InventoryHashCarryMixin", "weave.ReactorWeaveHeatMixin"}) {
            REQUIRES.put(name, WEAVE);
        }
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        int at = mixinClassName.indexOf(MARKER);
        String name = at < 0 ? mixinClassName : mixinClassName.substring(at + MARKER.length());
        String[] needs = REQUIRES.get(name);
        if (needs == null) {
            return false;
        }
        for (String mod : needs) {
            if (!EarlyModCheck.isModLoadedEarlySafe(mod)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
