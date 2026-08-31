package com.temog.notminelegacy.buildingbridges.compat.lso.client;

import com.mojang.logging.LogUtils;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Whether an Oculus/Iris shader pack is currently in use. Ported from the Legendary Survival Lite
 * fork's {@code client.shaders.ShaderPackDetector}; this module owns its own copy rather than
 * importing the fork's (the two vehicles ship independently and neither can see the other).
 *
 * <p>Iris and Oculus expose the same {@code net.irisshaders.iris.api.v0.IrisApi} entry point, so
 * one reflective handle covers both. The {@code Method} and the API singleton are resolved once at
 * class-init and the answer is refreshed once per client tick by
 * {@link LsoBlurGuardClientEvents} — never per frame, and never reflectively per frame, since the
 * only consumer ({@code LsoRenderBlurOverlayMixin}) runs inside a render event.
 *
 * <p>If a shader mod is installed but its API cannot be reached, a shader pack is reported ACTIVE.
 * Guessing "inactive" would let LSO hijack the post-processing chain under a shader pack, which is
 * the exact breakage this detector exists to prevent; the one-shot WARN keeps the fallback visible
 * instead of silent.
 *
 * <p>{@code @OnlyIn(Dist.CLIENT)} is load-bearing, not decorative: Forge's dist cleaner refuses to
 * load this class on a dedicated server, so an accidental server-side reference fails loudly at the
 * reference rather than reaching {@code ModList} lookups for client-only mods.
 */
@OnlyIn(Dist.CLIENT)
public final class LsoShaderPackDetector {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final String OCULUS_MODID = "oculus";
    private static final String IRIS_MODID = "iris";
    private static final String IRIS_API_CLASS = "net.irisshaders.iris.api.v0.IrisApi";

    private static final boolean SHADER_MOD_LOADED =
            ModList.get().isLoaded(OCULUS_MODID) || ModList.get().isLoaded(IRIS_MODID);

    private static Object irisApi;
    private static Method isShaderPackInUse;
    private static boolean apiUnavailable;
    private static boolean loggedFallback;

    private static boolean shaderPackActive;

    static {
        if (SHADER_MOD_LOADED) {
            try {
                Class<?> irisApiClass = Class.forName(IRIS_API_CLASS);
                irisApi = irisApiClass.getMethod("getInstance").invoke(null);
                isShaderPackInUse = irisApiClass.getMethod("isShaderPackInUse");
                // Resolved off the public API interface, so the (possibly non-public) implementation
                // class returned by getInstance() can never make the call inaccessible.
                apiUnavailable = irisApi == null;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                apiUnavailable = true;
            }
        }
    }

    private LsoShaderPackDetector() {}

    /** Whether Oculus or Iris is installed at all — the only case where any of this costs anything. */
    public static boolean isShaderModLoaded() {
        return SHADER_MOD_LOADED;
    }

    /**
     * Re-evaluates the cached answer. Must be called once per client tick so a shader pack
     * enabled or disabled mid-session is honoured without paying reflection per frame.
     */
    public static void updateCache() {
        if (!SHADER_MOD_LOADED) {
            shaderPackActive = false;
            return;
        }
        if (apiUnavailable) {
            shaderPackActive = true;
            logFallbackOnce();
            return;
        }
        try {
            Object inUse = isShaderPackInUse.invoke(irisApi);
            if (inUse instanceof Boolean active) {
                shaderPackActive = active;
                return;
            }
            apiUnavailable = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            apiUnavailable = true;
        }
        shaderPackActive = true;
        logFallbackOnce();
    }

    public static boolean isShaderPackActive() {
        return shaderPackActive;
    }

    private static void logFallbackOnce() {
        if (loggedFallback) {
            return;
        }
        loggedFallback = true;
        LOGGER.warn("[BuildingBridges] Oculus/Iris is installed but its shader-pack API ({}) could not be reached — "
                + "treating a shader pack as active, so Legendary Survival Overhaul's low-hydration blur stays "
                + "suppressed while client.lowHydrationBlurWithShaders is false.", IRIS_API_CLASS);
    }
}
