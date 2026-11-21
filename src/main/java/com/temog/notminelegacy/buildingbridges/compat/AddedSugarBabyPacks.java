package com.temog.notminelegacy.buildingbridges.compat;

import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Soft bridge to Added Sugar's baby-pack registry ({@code noaddedsugar:api.BabyPackApi#isRegistered(String)}).
 * No compile dependency: Added Sugar is optional, and every failure (mod absent, class or method missing,
 * invocation error) answers {@code false}, so Building Bridges falls back to plain CAC baby behaviour.
 * The target class name and signature are a stable reflection contract owned by Added Sugar.
 */
public final class AddedSugarBabyPacks {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String AS_MODID = "noaddedsugar";
    private static final String API_CLASS = "com.temog.notminelegacy.noaddedsugar.api.BabyPackApi";

    private static volatile MethodHandle handle;
    private static volatile boolean resolveFailed;

    private AddedSugarBabyPacks() {}

    /** True only when Added Sugar is loaded and has registered the baby pack in the given resourcepacks folder. */
    public static boolean isRegistered(String folder) {
        if (resolveFailed) return false;
        try {
            if (!ModList.get().isLoaded(AS_MODID)) return false;
            MethodHandle h = handle;
            if (h == null) {
                h = MethodHandles.publicLookup().findStatic(Class.forName(API_CLASS), "isRegistered",
                        MethodType.methodType(boolean.class, String.class));
                handle = h;
            }
            return (boolean) h.invokeExact(folder);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException | LinkageError t) {
            resolveFailed = true;
            LOGGER.warn("[BB] Added Sugar baby-pack API unavailable ({}); baby sleep clips stay off", t.toString());
            return false;
        } catch (Throwable t) {
            // invocation failure inside Added Sugar: do not latch, just answer false this call
            return false;
        }
    }
}
