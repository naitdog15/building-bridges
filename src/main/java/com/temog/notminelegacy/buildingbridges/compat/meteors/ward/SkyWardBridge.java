package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

/**
 * Reflection bridge to the Remnant Stars Sky Ward API
 * ({@code com.temog.notminelegacy.remnantstars.core.ritual.ward.SkyWardApi}, public static, JDK and Minecraft types
 * only). BB never links Remnant Stars: when the class or one of its three methods is missing (Remnant Stars absent or
 * older) the feature is silently off and one line is logged.
 *
 * <p>Contract (DESIGN.md): {@code boolean isWarded(ServerLevel, BlockPos)}, {@code boolean reportBlocked(ServerLevel,
 * BlockPos, String variantId, String particleId)}, {@code void registerTribute(ServerLevel, BlockPos, String particleId)}.
 * A throwing call is logged once and counts as "not warded" / "not reported".
 */
public final class SkyWardBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");

    public static final String API_CLASS = "com.temog.notminelegacy.remnantstars.core.ritual.ward.SkyWardApi";

    private static volatile boolean resolved;
    private static volatile MethodHandle isWarded;
    private static volatile MethodHandle reportBlocked;
    private static volatile MethodHandle registerTribute;
    private static volatile boolean warnedCall;

    /** Test hook: a stand-in for the Remnant Stars class. Null in normal play. */
    private static volatile Class<?> overrideClass;

    private SkyWardBridge() {}

    /** True when all three API methods resolved. Resolves once; logs the outcome once. */
    public static boolean available() {
        if (!resolved) {
            resolve();
        }
        return isWarded != null && reportBlocked != null && registerTribute != null;
    }

    /** Pure test helper: resolve against another class with the same three public static methods, then re-log nothing. */
    static void resolveAgainst(Class<?> api) {
        synchronized (SkyWardBridge.class) {
            overrideClass = api;
            resolved = false;
            isWarded = null;
            reportBlocked = null;
            registerTribute = null;
        }
        resolve();
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        List<String> missing = new ArrayList<>();
        try {
            Class<?> api = overrideClass != null ? overrideClass : loadClass();
            if (api == null) {
                LOGGER.info("[BuildingBridges] Sky Ward: Remnant Stars has no SkyWardApi (absent or older), the meteor ward hooks stay off");
                resolved = true;
                return;
            }
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle w = find(lookup, api, "isWarded", MethodType.methodType(boolean.class, ServerLevel.class, BlockPos.class), missing);
            MethodHandle r = find(lookup, api, "reportBlocked",
                    MethodType.methodType(boolean.class, ServerLevel.class, BlockPos.class, String.class, String.class), missing);
            MethodHandle t = find(lookup, api, "registerTribute",
                    MethodType.methodType(void.class, ServerLevel.class, BlockPos.class, String.class), missing);
            if (missing.isEmpty()) {
                isWarded = w;
                reportBlocked = r;
                registerTribute = t;
                LOGGER.info("[BuildingBridges] Sky Ward: Remnant Stars SkyWardApi found, meteor ward hooks ready");
            } else {
                LOGGER.info("[BuildingBridges] Sky Ward: Remnant Stars SkyWardApi lacks {} (older version), the meteor ward hooks stay off", missing);
            }
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] Sky Ward: could not look up the Remnant Stars SkyWardApi, the meteor ward hooks stay off", t);
        } finally {
            resolved = true;
        }
    }

    private static MethodHandle find(MethodHandles.Lookup lookup, Class<?> api, String name, MethodType type, List<String> missing) {
        try {
            return lookup.findStatic(api, name, type);
        } catch (ReflectiveOperationException | RuntimeException e) {
            missing.add(name);
            return null;
        }
    }

    private static Class<?> loadClass() {
        List<ClassLoader> loaders = new ArrayList<>();
        loaders.add(SkyWardBridge.class.getClassLoader());
        try {
            loaders.add(Thread.currentThread().getContextClassLoader());
        } catch (Throwable ignored) {
            // no context loader
        }
        for (ClassLoader l : loaders) {
            if (l == null) continue;
            try {
                return Class.forName(API_CLASS, true, l);
            } catch (ClassNotFoundException | LinkageError ignored) {
                // try the next loader
            }
        }
        return null;
    }

    /** True when the position lies in an active ward of that dimension. False when the API is missing or throws. */
    public static boolean isWarded(ServerLevel level, BlockPos pos) {
        MethodHandle h = isWarded;
        if (h == null) {
            return false;
        }
        try {
            return (boolean) h.invoke(level, pos);
        } catch (Throwable t) {
            warnCall("isWarded", t);
            return false;
        }
    }

    /** Tells Remnant Stars a meteor was blocked at {@code landing}. True when it accepted (the point is warded). */
    public static boolean reportBlocked(ServerLevel level, BlockPos landing, String variantId, String particleId) {
        MethodHandle h = reportBlocked;
        if (h == null) {
            return false;
        }
        try {
            return (boolean) h.invoke(level, landing, variantId, particleId);
        } catch (Throwable t) {
            warnCall("reportBlocked", t);
            return false;
        }
    }

    /** Tells Remnant Stars the tribute chest now exists. */
    public static void registerTribute(ServerLevel level, BlockPos chestPos, String particleId) {
        MethodHandle h = registerTribute;
        if (h == null) {
            return;
        }
        try {
            h.invoke(level, chestPos, particleId);
        } catch (Throwable t) {
            warnCall("registerTribute", t);
        }
    }

    private static void warnCall(String what, Throwable t) {
        if (!warnedCall) {
            warnedCall = true;
            LOGGER.warn("[BuildingBridges] Sky Ward: SkyWardApi." + what + " threw; further failures are silent", t);
        }
    }
}
