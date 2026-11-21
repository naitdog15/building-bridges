package com.temog.notminelegacy.buildingbridges.compat.meteors;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cached reflection into Oh My Meteors (OMM) for the AE2 meteor variant. Oh My Meteors is NOT a compile-time
 * dependency, so nothing here names an OMM type: classes are found by string name, members are looked up by
 * name and exact parameter types, and every signature below uses only vanilla types.
 *
 * <p>Style follows compat/dnl/DnlReflection: string constants, cached {@link Method}/{@link Field} handles,
 * one log line per failure, fail open. "Fail open" here means the AE2 variant steps aside and the meteor
 * lands as plain Oh My Meteors. The one deliberate exception is {@link #regionAllows}: if the region check
 * cannot run, it answers FALSE so BB never builds in a place it could not check.
 *
 * <p>Descriptors (all from OMM 1.5.0 source, NOT yet checked against a shipped jar):
 * explodeMeteor()V, detonateSimple(I)V, isScatterMeteor()Z, isSilenced()Z, getSize()I, setSize(I)V,
 * protected boolean field "exploded", static MeteorUtils.canSpawnInModdedRegion(ServerLevel, BlockPos)Z,
 * static OhMyMeteors.CONFIG (public) -> meteorBehaviourSection (public) -> meteor_structure, only_replace_air,
 * meteor_griefing (public booleans).
 *
 * <p>Resolution happens in two ways. {@link #auditSeam()} resolves by class name (works at server start with
 * no meteor around). {@link #resolve(Entity)} resolves from a live meteor. A live attempt is made at most once;
 * a name attempt at most once; a success from either is final. The per-entity accessors resolve on first use,
 * so the join roll can call them before the impact code ever runs.
 */
public final class MeteorsOmmReflection {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsOmmReflection.class);

    public static final String ENTITY_CLASS = "me.emafire003.dev.ohmymeteors.entities.MeteorProjectileEntity";
    public static final String UTILS_CLASS = "me.emafire003.dev.ohmymeteors.util.MeteorUtils";
    public static final String MAIN_CLASS = "me.emafire003.dev.ohmymeteors.OhMyMeteors";

    private static final Object LOCK = new Object();
    /** Keys that already produced a log line, so a broken handle logs once and not on every tick. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    /** Boolean config fields of OMM's meteorBehaviourSection, by name. */
    private static final Map<String, Field> SETTING_FIELDS = new ConcurrentHashMap<>();

    private static volatile boolean nameAttempted;
    private static volatile boolean liveAttempted;
    /** True when every REQUIRED handle was found. */
    private static volatile boolean ready;
    /** Problems from the last resolution, human readable. Optional-member problems are worded "optional". */
    private static volatile List<String> problems = List.of();

    private static volatile Class<?> entityClass;
    private static volatile Method explodeMeteorMethod;
    private static volatile Method getSizeMethod;
    private static volatile Method isScatterMethod;
    private static volatile Method isSilencedMethod;
    private static volatile Method setSizeMethod;
    private static volatile Method detonateSimpleMethod;
    private static volatile Method regionMethod;
    private static volatile Field explodedField;
    /** OMM's public double field "accelerationPower" (declared by OMM itself, so its name is not remapped). */
    private static volatile Field accelerationField;
    private static volatile Field configField;
    private static volatile Field sectionField;

    private MeteorsOmmReflection() {}

    // ---------------------------------------------------------------- resolution

    /**
     * Resolves every handle from a live meteor. Idempotent. Returns true when ALL required handles exist
     * (getSize, isScatterMeteor, detonateSimple, the region check).
     */
    public static boolean resolve(Entity meteor) {
        try {
            if (ready && (meteor == null || sameClass(meteor))) {
                return true;
            }
            synchronized (LOCK) {
                if (ready && (meteor == null || sameClass(meteor))) {
                    return true;
                }
                if (meteor == null) {
                    if (!nameAttempted && !liveAttempted) {
                        resolveByName();
                    }
                    return ready;
                }
                if (liveAttempted) {
                    return ready;
                }
                liveAttempted = true;
                Class<?> found = findInHierarchy(meteor.getClass());
                if (found == null) {
                    // Not an Oh My Meteors projectile after all. Leave any earlier result alone.
                    warnOnce("hierarchy", "The entity " + meteor.getClass().getName() + " does not extend " + ENTITY_CLASS, null);
                    return ready;
                }
                doResolve(found, "live meteor");
                return ready;
            }
        } catch (Throwable t) {
            warnOnce("resolve", "Could not resolve the Oh My Meteors members; the AE2 variant stays out of the way", t);
            return false;
        }
    }

    /**
     * Human-readable problems with the seam to Oh My Meteors, empty when everything the variant needs is
     * reachable. Works without a live entity (resolves by class name). Also updates
     * MeteorsStatus.ae2OmmSeamResolved. Never throws.
     */
    public static List<String> auditSeam() {
        try {
            synchronized (LOCK) {
                if (!ready && !nameAttempted && !liveAttempted) {
                    resolveByName();
                }
                return new ArrayList<>(problems);
            }
        } catch (Throwable t) {
            warnOnce("audit", "The Oh My Meteors seam check failed", t);
            List<String> out = new ArrayList<>();
            out.add("the seam check threw " + t + " (see the log)");
            return out;
        }
    }

    /** One short line for /bb meteors status. Never throws. */
    public static String describe() {
        try {
            synchronized (LOCK) {
                if (!ready && !nameAttempted && !liveAttempted) {
                    resolveByName();
                }
            }
            StringBuilder sb = new StringBuilder();
            sb.append("members ").append(ready ? "all found" : "INCOMPLETE");
            sb.append(" (explodeMeteor ").append(mark(explodeMeteorMethod));
            sb.append(", getSize ").append(mark(getSizeMethod));
            sb.append(", isScatterMeteor ").append(mark(isScatterMethod));
            sb.append(", detonateSimple(I) ").append(mark(detonateSimpleMethod));
            sb.append(", region check ").append(mark(regionMethod));
            sb.append(", isSilenced ").append(mark(isSilencedMethod));
            sb.append(", setSize ").append(mark(setSizeMethod));
            sb.append(", exploded field ").append(mark(explodedField));
            sb.append(", accelerationPower ").append(mark(accelerationField));
            sb.append(", CONFIG ").append(mark(configField)).append(")");
            List<String> p = problems;
            if (!p.isEmpty()) {
                sb.append("; first problem: ").append(p.get(0));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "seam description unavailable";
        }
    }

    private static String mark(Object handle) {
        return handle != null ? "ok" : "MISSING";
    }

    private static boolean sameClass(Entity meteor) {
        Class<?> c = entityClass;
        return c != null && c.isInstance(meteor);
    }

    /** Resolve from class names only. Caller holds LOCK. */
    private static void resolveByName() {
        nameAttempted = true;
        Class<?> found = loadClass(ENTITY_CLASS, MeteorsOmmReflection.class.getClassLoader());
        if (found == null) {
            record(List.of("class " + ENTITY_CLASS + " not found (is Oh My Meteors loaded and a different version?)"), false);
            return;
        }
        doResolve(found, "class name");
    }

    /** The class named ENTITY_CLASS in the entity's class chain, or null. */
    private static Class<?> findInHierarchy(Class<?> start) {
        for (Class<?> c = start; c != null && c != Object.class; c = c.getSuperclass()) {
            if (ENTITY_CLASS.equals(c.getName())) {
                return c;
            }
        }
        return null;
    }

    /** Looks up every handle on the given entity class. Caller holds LOCK. */
    private static void doResolve(Class<?> cls, String how) {
        List<String> p = new ArrayList<>();
        ClassLoader omm = cls.getClassLoader();

        Method explode = method(cls, "explodeMeteor", void.class);
        // Only informational: the mixin injects into explodeMeteor by name and never calls it through this handle,
        // so a non-public method must not switch the whole variant off.
        if (explode == null) p.add("optional: public explodeMeteor()V not found on " + cls.getSimpleName() + " (the mixin does not need it public)");
        Method size = method(cls, "getSize", int.class);
        if (size == null) p.add("getSize()I not found on " + cls.getSimpleName());
        Method scatter = method(cls, "isScatterMeteor", boolean.class);
        if (scatter == null) p.add("isScatterMeteor()Z not found on " + cls.getSimpleName());
        Method detonate = method(cls, "detonateSimple", void.class, int.class);
        if (detonate == null) p.add("detonateSimple(I)V not found on " + cls.getSimpleName() + " (no reduced blast)");
        Method silenced = method(cls, "isSilenced", boolean.class);
        if (silenced == null) p.add("optional: isSilenced()Z not found (impact sound will not honour silenced meteors)");
        Method setSize = method(cls, "setSize", void.class, int.class);
        if (setSize == null) p.add("optional: setSize(I)V not found (the debug spawn command cannot resize)");

        Field exploded = null;
        for (Class<?> c = cls; c != null && c != Object.class && exploded == null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField("exploded");
                if (f.getType() == boolean.class) {
                    f.setAccessible(true);
                    exploded = f;
                }
            } catch (NoSuchFieldException ignored) {
                // try the parent class
            } catch (Throwable t) {
                warnOnce("exploded", "Could not open the Oh My Meteors 'exploded' field", t);
            }
        }
        if (exploded == null) p.add("optional: boolean field 'exploded' not found (a later hit on the same meteor is not blocked; the entity is discarded anyway)");

        Field accel = null;
        try {
            Field f = cls.getField("accelerationPower");
            if (f.getType() == double.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                accel = f;
            }
        } catch (NoSuchFieldException ignored) {
            // reported below
        } catch (Throwable t) {
            warnOnce("accel", "Could not open the Oh My Meteors 'accelerationPower' field", t);
        }
        if (accel == null) p.add("optional: double field 'accelerationPower' not found (the Sky Stone fall speed cannot be tuned)");

        Method region = null;
        Class<?> utils = loadClass(UTILS_CLASS, omm);
        if (utils == null) {
            p.add("class " + UTILS_CLASS + " not found (no region protection check, so no site will be placed)");
        } else {
            try {
                Method m = utils.getMethod("canSpawnInModdedRegion", ServerLevel.class, BlockPos.class);
                if (m.getReturnType() == boolean.class && java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                    region = m;
                }
            } catch (NoSuchMethodException ignored) {
                // reported below
            } catch (Throwable t) {
                warnOnce("region", "Could not look up MeteorUtils.canSpawnInModdedRegion", t);
            }
            if (region == null) {
                p.add("static MeteorUtils.canSpawnInModdedRegion(ServerLevel, BlockPos)Z not found (no region protection check, so no site will be placed)");
            }
        }

        Field config = null;
        Class<?> main = loadClass(MAIN_CLASS, omm);
        if (main != null) {
            try {
                Field f = main.getField("CONFIG");
                f.setAccessible(true);
                config = f;
            } catch (NoSuchFieldException ignored) {
                // reported below
            } catch (Throwable t) {
                warnOnce("config", "Could not open OhMyMeteors.CONFIG", t);
            }
        }
        if (config == null) p.add("optional: OhMyMeteors.CONFIG not found (the variant assumes OMM defaults: structures on, air-only off, griefing on)");

        entityClass = cls;
        explodeMeteorMethod = explode;
        getSizeMethod = size;
        isScatterMethod = scatter;
        detonateSimpleMethod = detonate;
        isSilencedMethod = silenced;
        setSizeMethod = setSize;
        explodedField = exploded;
        accelerationField = accel;
        regionMethod = region;
        configField = config;
        sectionField = null;
        SETTING_FIELDS.clear();

        boolean allRequired = size != null && scatter != null && detonate != null && region != null;
        record(p, allRequired);
        if (!allRequired) {
            LOGGER.warn("[BuildingBridges] AE2 meteor variant: could not reach every Oh My Meteors member needed (resolved from {}): {}. "
                    + "Tagged meteors will land as plain Oh My Meteors.", how, p);
        } else {
            LOGGER.info("[BuildingBridges] AE2 meteor variant: Oh My Meteors members resolved from {}.", how);
        }
    }

    private static void record(List<String> p, boolean allRequired) {
        problems = List.copyOf(p);
        ready = allRequired;
        MeteorsStatus.ae2OmmSeamResolved = allRequired;
    }

    /** Public no-arg-or-typed method with an exact return type, or null. */
    private static Method method(Class<?> cls, String name, Class<?> returnType, Class<?>... params) {
        try {
            Method m = cls.getMethod(name, params);
            if (m.getReturnType() != returnType) {
                return null;
            }
            return m;
        } catch (NoSuchMethodException e) {
            return null;
        } catch (Throwable t) {
            warnOnce("method:" + name, "Could not look up the Oh My Meteors method " + name, t);
            return null;
        }
    }

    /** Class.forName without initialising, trying the given loader, BB's loader, then the context loader. */
    private static Class<?> loadClass(String name, ClassLoader preferred) {
        List<ClassLoader> loaders = new ArrayList<>();
        if (preferred != null) loaders.add(preferred);
        loaders.add(MeteorsOmmReflection.class.getClassLoader());
        try {
            loaders.add(Thread.currentThread().getContextClassLoader());
        } catch (Throwable ignored) {
            // no context loader
        }
        for (ClassLoader l : loaders) {
            if (l == null) continue;
            try {
                return Class.forName(name, false, l);
            } catch (ClassNotFoundException | LinkageError ignored) {
                // try the next loader
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- entity accessors

    /** The meteor's size (1..50), or -1 on any failure. */
    public static int getSize(Entity e) {
        try {
            if (e == null || !ensure(e) || getSizeMethod == null) return -1;
            Object v = getSizeMethod.invoke(e);
            return v instanceof Integer i ? i : -1;
        } catch (Throwable t) {
            warnOnce("getSize", "OMM getSize() failed", unwrap(t));
            return -1;
        }
    }

    /** True when this is a scatter child. Returns TRUE on any failure: unknown means not eligible. */
    public static boolean isScatter(Entity e) {
        try {
            if (e == null || !ensure(e) || isScatterMethod == null) return true;
            Object v = isScatterMethod.invoke(e);
            return !(v instanceof Boolean b) || b;
        } catch (Throwable t) {
            warnOnce("isScatter", "OMM isScatterMeteor() failed", unwrap(t));
            return true;
        }
    }

    /** True when the meteor is silenced (shower members). False on any failure. */
    public static boolean isSilenced(Entity e) {
        try {
            if (e == null || !ensure(e) || isSilencedMethod == null) return false;
            Object v = isSilencedMethod.invoke(e);
            return v instanceof Boolean b && b;
        } catch (Throwable t) {
            warnOnce("isSilenced", "OMM isSilenced() failed", unwrap(t));
            return false;
        }
    }

    /** Sets the meteor size (used by the debug spawn command). False when the handle is missing or it threw. */
    public static boolean setSize(Entity e, int size) {
        try {
            if (e == null || !ensure(e) || setSizeMethod == null) return false;
            setSizeMethod.invoke(e, size);
            return true;
        } catch (Throwable t) {
            warnOnce("setSize", "OMM setSize(int) failed", unwrap(t));
            return false;
        }
    }

    /** Runs OMM's own simple explosion with extra power added to its formula. False when the handle is missing or it threw. */
    public static boolean detonateSimple(Entity e, int extraPower) {
        try {
            if (e == null || !ensure(e) || detonateSimpleMethod == null) return false;
            detonateSimpleMethod.invoke(e, extraPower);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] OMM detonateSimple({}) threw; continuing with the site", extraPower, unwrap(t));
            return false;
        }
    }

    /** OMM's fall acceleration (normally 0.1), or -1 when the field cannot be read. */
    public static double getAcceleration(Entity e) {
        try {
            if (e == null || !ensure(e) || accelerationField == null) return -1.0;
            return accelerationField.getDouble(e);
        } catch (Throwable t) {
            warnOnce("getAccel", "OMM accelerationPower could not be read", unwrap(t));
            return -1.0;
        }
    }

    /** Sets OMM's fall acceleration. False when the field is missing or the write failed. */
    public static boolean setAcceleration(Entity e, double value) {
        try {
            if (e == null || !ensure(e) || accelerationField == null) return false;
            accelerationField.setDouble(e, value);
            return true;
        } catch (Throwable t) {
            warnOnce("setAccel", "OMM accelerationPower could not be written", unwrap(t));
            return false;
        }
    }

    /** Sets OMM's protected 'exploded' flag so a later hit cannot run the impact twice. Best effort, silent. */
    public static void markExploded(Entity e) {
        try {
            Field f = explodedField;
            if (e == null || f == null || !f.getDeclaringClass().isInstance(e)) return;
            f.setBoolean(e, true);
        } catch (Throwable t) {
            warnOnce("markExploded", "Could not set OMM's 'exploded' flag", t);
        }
    }

    // ---------------------------------------------------------------- static helpers

    /**
     * Asks OMM whether a meteor may act at this position (Flan, YAWP, Open Parties and Claims, ...).
     * Handle missing or any failure -> FALSE, so BB refuses to place a site it could not check.
     */
    public static boolean regionAllows(ServerLevel level, BlockPos pos) {
        try {
            if (level == null || pos == null) return false;
            if (regionMethod == null) {
                synchronized (LOCK) {
                    if (regionMethod == null && !ready && !nameAttempted && !liveAttempted) {
                        resolveByName();
                    }
                }
            }
            Method m = regionMethod;
            if (m == null) return false;
            Object v = m.invoke(null, level, pos);
            return v instanceof Boolean b && b;
        } catch (Throwable t) {
            warnOnce("region", "OMM canSpawnInModdedRegion failed; refusing the AE2 site", unwrap(t));
            return false;
        }
    }

    /** OMM meteor_structure. Failure -> true (OMM default). */
    public static boolean ommMeteorStructureEnabled() {
        return setting("meteor_structure", true);
    }

    /** OMM only_replace_air. Failure -> false (OMM default). */
    public static boolean ommOnlyReplaceAir() {
        return setting("only_replace_air", false);
    }

    /** OMM meteor_griefing. Failure -> true (OMM default). */
    public static boolean ommMeteorGriefing() {
        return setting("meteor_griefing", true);
    }

    // ---------------------------------------------------------------- internals

    /** Resolves from the live entity on first use. True when the entity class matches the cached handles. */
    private static boolean ensure(Entity e) {
        if (entityClass != null && entityClass.isInstance(e)) {
            return true;
        }
        resolve(e);
        Class<?> c = entityClass;
        return c != null && c.isInstance(e);
    }

    /** Reads one boolean from OhMyMeteors.CONFIG.meteorBehaviourSection at call time (config can be edited live). */
    private static boolean setting(String name, boolean def) {
        try {
            Field cf = configField;
            if (cf == null) {
                synchronized (LOCK) {
                    if (configField == null && !ready && !nameAttempted && !liveAttempted) {
                        resolveByName();
                    }
                }
                cf = configField;
                if (cf == null) return def;
            }
            Object config = cf.get(null);
            if (config == null) return def;
            Field sf = sectionField;
            if (sf == null || !sf.getDeclaringClass().isInstance(config)) {
                sf = config.getClass().getField("meteorBehaviourSection");
                sf.setAccessible(true);
                sectionField = sf;
            }
            Object section = sf.get(config);
            if (section == null) return def;
            Field f = SETTING_FIELDS.get(name);
            if (f == null || !f.getDeclaringClass().isInstance(section)) {
                f = section.getClass().getField(name);
                f.setAccessible(true);
                SETTING_FIELDS.put(name, f);
            }
            return f.getBoolean(section);
        } catch (Throwable t) {
            warnOnce("setting:" + name, "Could not read OMM config '" + name + "'; assuming its default (" + def + ")", t);
            return def;
        }
    }

    private static Throwable unwrap(Throwable t) {
        if (t instanceof InvocationTargetException ite && ite.getCause() != null) {
            return ite.getCause();
        }
        return t;
    }

    private static void warnOnce(String key, String text, Throwable t) {
        if (WARNED.add(key)) {
            if (t == null) {
                LOGGER.warn("[BuildingBridges] AE2 meteor variant: {}", text);
            } else {
                LOGGER.warn("[BuildingBridges] AE2 meteor variant: " + text, t);
            }
        }
    }
}
