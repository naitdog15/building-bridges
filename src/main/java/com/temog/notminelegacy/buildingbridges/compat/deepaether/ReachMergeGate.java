package com.temog.notminelegacy.buildingbridges.compat.deepaether;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.List;

/**
 * The single "may the Reach merge bridge run" decision, plus the ids the bridge speaks in.
 *
 * <p>Deliberately imports nothing from any bridged mod, so {@link
 * com.temog.notminelegacy.buildingbridges.BuildingBridges} can ask it unconditionally and only
 * touch {@link ReachMergeBridge} / {@link ReachMergeHandler} (which do import Aether and Curios)
 * once it says yes.
 *
 * <p>Both sides of the bridge must be initialised, along with what each side itself depends on:
 * Overdue Overhauls (+ Not Mine Legacy, its hard dependency) and Deep Aether (+ Aether and
 * AeroBlender, its hard dependencies, + Curios, which Aether's gloves live in). The mixin plugin
 * ({@code BuildingBridgesMixinPlugin}) mirrors this list as private literals for the loot mixin,
 * because it runs before this class is safely loadable — change one, change both.
 */
public final class ReachMergeGate {

    public static final String OO_MODID = "overdueoverhauls";
    public static final String NML_MODID = "notminelegacy";
    public static final String DEEP_AETHER_MODID = "deep_aether";
    public static final String AETHER_MODID = "aether";
    public static final String AEROBLENDER_MODID = "aeroblender";
    public static final String CURIOS_MODID = "curios";

    /** The one enchantment the bridge makes of both: Overdue Overhauls' Reach. */
    public static final ResourceLocation OO_REACH = new ResourceLocation(OO_MODID, "reach");
    /** Deep Aether's Gloves Block Reach, which Reach absorbs. */
    public static final ResourceLocation DEEP_AETHER_GLOVES_REACH =
            new ResourceLocation(DEEP_AETHER_MODID, "gloves_reach");

    private static final String[] REQUIRED = {
            OO_MODID, NML_MODID, DEEP_AETHER_MODID, AETHER_MODID, AEROBLENDER_MODID, CURIOS_MODID
    };

    private ReachMergeGate() {}

    public static boolean isOpen() {
        return missing().isEmpty();
    }

    /** Required mod ids that are not loaded, for the "skipped" log line. */
    public static List<String> missing() {
        ModList mods = ModList.get();
        List<String> absent = new ArrayList<>();
        for (String modId : REQUIRED) {
            if (!mods.isLoaded(modId)) absent.add(modId);
        }
        return absent;
    }
}
