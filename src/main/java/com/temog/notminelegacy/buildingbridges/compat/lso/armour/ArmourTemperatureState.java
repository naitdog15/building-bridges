package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import java.util.function.Function;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/**
 * Small shared state of the Armour Temperature bridge. LSO-free so the tooltip and table can read it; the LSO-facing
 * classes fill it in.
 */
public final class ArmourTemperatureState {
    private ArmourTemperatureState() {}

    public static final String LSO_MODID = "legendarysurvivaloverhaul";
    /** The only LSO version the mixins are pinned to (same as BuildingBridgesMixinPlugin). */
    public static final String LSO_SUPPORTED = "2.4.6";

    /** Returns {cold, heat} item resistance LSO has for an item id, or null. Set by the LSO-facing wiring. */
    public static volatile Function<ResourceLocation, float[]> lsoData = null;

    /** Add-on that contributes to the same temperature maths (the Tinkers bridge), or null. Set at common setup only when its mods are present. */
    public static volatile TemperatureAddOn addOn = null;

    /** False when the startup probe saw NO effect of the target-shift mixin on LSO's getPlayerTargetTemperature (tooltips then stop promising it). */
    public static volatile boolean shiftHookApplied = true;

    /** False when the startup probe saw NO effect of the speed mixin on LSO's tickTemperature. */
    public static volatile boolean speedHookApplied = true;

    /** False when the startup probe saw NO effect of the Tinkers pull mixin on LSO's tickTemperature (Temperature Immunity's pull; its tooltip claim must then be hidden). */
    public static volatile boolean pullHookApplied = true;

    public static boolean lsoLoaded() {
        return ModList.get().isLoaded(LSO_MODID);
    }

    /** LSO present AND the version the speed mixin is pinned to (so a tooltip never promises a lever that is not attached). */
    public static boolean lsoSupported() {
        return ModList.get().getModContainerById(LSO_MODID)
                .map(c -> c.getModInfo().getVersion().toString().contains(LSO_SUPPORTED)).orElse(false);
    }

    /** {cold, heat} resistance of an item id from LSO's resolved item data; zeros when none. */
    public static float[] lsoResistance(ResourceLocation id) {
        Function<ResourceLocation, float[]> f = lsoData;
        float[] r = f == null ? null : f.apply(id);
        return r == null ? ZERO : r;
    }

    private static final float[] ZERO = {0.0f, 0.0f};
}
