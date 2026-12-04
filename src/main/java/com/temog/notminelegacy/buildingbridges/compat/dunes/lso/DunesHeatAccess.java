package com.temog.notminelegacy.buildingbridges.compat.dunes.lso;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Soft, reflective read of The Dunes' public heat API {@code com.temog.thedunes.weather.DunesHeat}
 * ({@code strength(ServerLevel)}, {@code biomeWeight(ServerLevel, BlockPos)}, {@code isActive(ServerLevel)}).
 * Imports NO LSO and NO thedunes type, so BuildingBridges keeps no compile dependency on The Dunes
 * (BB's Dunes bridge is data/processor based and has no weather reader). Resolved once; any failure
 * (class missing, older Dunes, signature drift) logs one WARN and every read returns 0 / false.
 * Server thread only, O(1), no chunk loads (the Dunes API reads stored biomes of loaded chunks).
 */
final class DunesHeatAccess {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CLASS = "com.temog.thedunes.weather.DunesHeat";

    private static volatile boolean resolved;
    private static MethodHandle strength;
    private static MethodHandle biomeWeight;
    private static MethodHandle isActive;

    private DunesHeatAccess() {}

    private static void resolve() {
        if (resolved) return;
        synchronized (DunesHeatAccess.class) {
            if (resolved) return;
            try {
                Class<?> c = Class.forName(CLASS, false, DunesHeatAccess.class.getClassLoader());
                MethodHandles.Lookup lk = MethodHandles.publicLookup();
                strength = find(lk, c, "strength", 1);
                biomeWeight = find(lk, c, "biomeWeight", 2);
                isActive = find(lk, c, "isActive", 1);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                strength = biomeWeight = isActive = null;
                LOGGER.warn("[BuildingBridges] The Dunes heat API unavailable ({}); LSO dunes_heatwave modifier stays at 0", e.toString());
            }
            resolved = true;
        }
    }

    private static MethodHandle find(MethodHandles.Lookup lk, Class<?> c, String name, int arity) throws IllegalAccessException {
        for (Method m : c.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == arity && Modifier.isStatic(m.getModifiers())
                    && m.getParameterTypes()[0].isAssignableFrom(ServerLevel.class)) {
                return lk.unreflect(m);
            }
        }
        throw new IllegalStateException("no static " + name + "/" + arity + " on " + CLASS);
    }

    /** strength * biomeWeight (0..1), 0 when inactive or unavailable. Sky exposure is the caller's job. */
    static float heatAt(ServerLevel level, BlockPos pos) {
        resolve();
        if (strength == null) return 0.0F;
        try {
            if (!(boolean) isActive.invoke(level)) return 0.0F;
            float s = ((Number) strength.invoke(level)).floatValue();
            if (!(s > 0.0F)) return 0.0F;
            float w = ((Number) biomeWeight.invoke(level, pos)).floatValue();
            if (!(w > 0.0F)) return 0.0F;
            return Math.min(s, 1.0F) * Math.min(w, 1.0F);
        } catch (Throwable t) {
            strength = null; // fail closed for the session
            LOGGER.warn("[BuildingBridges] The Dunes heat API call failed ({}); LSO dunes_heatwave modifier disabled", t.toString());
            return 0.0F;
        }
    }
}
