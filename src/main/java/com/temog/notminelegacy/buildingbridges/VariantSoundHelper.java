package com.temog.notminelegacy.buildingbridges;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Detects whether a living entity has a Vanilla Backport biome variant (warm/cold)
 * and returns the variant type string. Used by entity sound mixins to select
 * pitch-shifted sound events.
 *
 * Extracts the texture ResourceLocation path from the VB variant record and checks
 * for "warm" or "cold" in the path. Same proven approach as VariantCombinerHelper.
 *
 * All VB access is via cached reflection — no compile-time dependency.
 * Safe on both client and dedicated server.
 */
public final class VariantSoundHelper {
    private static final Logger LOGGER = LogManager.getLogger("NotMineLegacy/VariantSound");

    // VB reflection handles — same chain as VariantCombinerHelper
    private static Method vbGetHolder;   // VariantHolder.vb$getVariantHolder(LivingEntity)
    private static Method vbGetVariant;  // holder.vb$getVariant()
    private static Method vbAsset;       // ModelAndTexture.asset()
    private static Method vbPath;        // ClientAsset.path()
    private static boolean vbReady;
    private static boolean initialized;

    /** Cache: variant concrete class → its modelAndTexture() accessor */
    private static final Map<Class<?>, Method> MODEL_AND_TEXTURE_CACHE = new ConcurrentHashMap<>();

    private VariantSoundHelper() {}

    /** Lazy-init reflection handles. Safe to call repeatedly. */
    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            Class<?> vh = Class.forName(
                    "com.blackgear.vanillabackport.common.api.variant.VariantHolder");
            vbGetHolder  = vh.getMethod("vb$getVariantHolder", LivingEntity.class);
            vbGetVariant = vh.getMethod("vb$getVariant");

            Class<?> mat = Class.forName(
                    "com.blackgear.vanillabackport.common.api.variant.ModelAndTexture");
            Class<?> ca  = Class.forName(
                    "com.blackgear.vanillabackport.common.api.variant.ClientAsset");
            vbAsset = mat.getMethod("asset");
            vbPath  = ca.getMethod("path");

            vbReady = true;
            LOGGER.debug("VB variant detection active for variant sounds");
        } catch (Throwable t) {
            vbReady = false;
            LOGGER.debug("VB not found — variant sounds disabled");
        }
    }

    /**
     * Returns {@code "warm"}, {@code "cold"}, or {@code null} (temperate / vanilla).
     * Extracts the texture path from the VB variant and checks for biome keywords.
     * Gracefully returns null if VB is absent or an error occurs.
     */
    public static String getVariantType(LivingEntity entity) {
        init();
        if (!vbReady) return null;

        try {
            Object holder = vbGetHolder.invoke(null, entity);
            if (holder == null) return null;

            Object variant = vbGetVariant.invoke(holder);
            if (variant == null) return null;

            // variant.modelAndTexture().asset().path() → ResourceLocation
            Method matMethod = MODEL_AND_TEXTURE_CACHE.computeIfAbsent(variant.getClass(), cls -> {
                try {
                    return cls.getMethod("modelAndTexture");
                } catch (Throwable t) {
                    return null;
                }
            });
            if (matMethod == null) return null;

            Object mat   = matMethod.invoke(variant);
            Object asset = vbAsset.invoke(mat);
            ResourceLocation texPath = (ResourceLocation) vbPath.invoke(asset);

            if (texPath == null) return null;

            // Texture paths contain the variant key, e.g. ".../warm_cow.png", ".../cold_pig.png"
            String path = texPath.getPath().toLowerCase();
            if (path.contains("warm")) return "warm";
            if (path.contains("cold")) return "cold";
            return null; // temperate — use vanilla sound
        } catch (Throwable t) {
            return null;
        }
    }
}
